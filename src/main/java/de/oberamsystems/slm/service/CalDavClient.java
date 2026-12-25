package de.oberamsystems.slm.service;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import de.oberamsystems.slm.config.CalDavProperties;

@Service
public class CalDavClient {

	private static final Logger log = LoggerFactory.getLogger(CalDavClient.class);

	private static final String DAV_NS = "DAV:";
	private static final String CALDAV_NS = "urn:ietf:params:xml:ns:caldav";
	private static final String CS_NS = "http://calendarserver.org/ns/";
	private static final String APPLE_NS = "http://apple.com/ns/ical/";

	public record DiscoveredCalendar(
			String href,
			String displayName,
			@Nullable String color,
			@Nullable String ctag,
			boolean supportsEvents,
			boolean supportsTasks) {
	}

	public record RemoteCalendarObject(
			String href,
			@Nullable String etag,
			String rawIcal) {
	}

	public record PutResult(
			int statusCode,
			@Nullable String etag) {
	}

	private final CalDavProperties properties;
	private final HttpClient httpClient;

	public CalDavClient(CalDavProperties properties) {
		this.properties = properties;
		this.httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(15))
				.followRedirects(HttpClient.Redirect.NORMAL)
				.build();
	}

	public List<DiscoveredCalendar> discoverCalendars() {
		String configuredBase = properties.getBaseUrl().trim();
		if (configuredBase.isEmpty()) {
			throw new IllegalStateException("CalDAV base URL is not configured.");
		}

		String homeUrl = resolveEffectiveCalendarHomeUrl(configuredBase);
		log.info("Discovering CalDAV calendars at {}", homeUrl);

		String propfindXml = """
				<?xml version="1.0" encoding="utf-8" ?>
				<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/" xmlns:a="http://apple.com/ns/ical/">
				  <d:prop>
				    <d:resourcetype />
				    <d:displayname />
				    <cs:getctag />
				    <a:calendar-color />
				    <c:supported-calendar-component-set />
				  </d:prop>
				</d:propfind>
				""";

		HttpResponse<String> response = sendWebDavRequest(homeUrl, "PROPFIND", "1", propfindXml, null, false);
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IllegalStateException("CalDAV PROPFIND failed with HTTP " + response.statusCode() + " at " + homeUrl);
		}

		URI homeUri = URI.create(homeUrl);
		return parseDiscoveredCalendars(homeUri, response.body());
	}

	/**
	 * Performs RFC 4791 / RFC 5397 CalDAV discovery:
	 * <ol>
	 *   <li>If {@code baseUrl} already targets {@code /calendars/...}, use it directly.</li>
	 *   <li>Otherwise, PROPFIND Depth: 0 on {@code baseUrl} for {@code calendar-home-set} or {@code current-user-principal}.</li>
	 *   <li>If a principal href is returned, PROPFIND Depth: 0 on it for {@code calendar-home-set}.</li>
	 *   <li>Falls back to {@link CalDavProperties#resolveCalendarHomeUrl()} if discovery properties are absent.</li>
	 * </ol>
	 */
	private String resolveEffectiveCalendarHomeUrl(String configuredBase) {
		if (properties.isDirectCalendarHomeUrl()) {
			return properties.resolveCalendarHomeUrl();
		}

		String probeUrl = configuredBase.endsWith("/") ? configuredBase : configuredBase + "/";
		try {
			String principalProbeXml = """
					<?xml version="1.0" encoding="utf-8" ?>
					<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
					  <d:prop>
					    <d:current-user-principal />
					    <c:calendar-home-set />
					  </d:prop>
					</d:propfind>
					""";
			HttpResponse<String> probeResp = sendWebDavRequest(probeUrl, "PROPFIND", "0", principalProbeXml, null, false);
			if (probeResp.statusCode() >= 200 && probeResp.statusCode() < 300) {
				Document doc = parseXmlSecurely(probeResp.body());
				String directHomeHref = extractHrefInside(doc, CALDAV_NS, "calendar-home-set");
				if (directHomeHref != null) {
					return ensureTrailingSlash(URI.create(probeUrl).resolve(directHomeHref).toString());
				}
				String principalHref = extractHrefInside(doc, DAV_NS, "current-user-principal");
				if (principalHref != null) {
					String principalUrl = URI.create(probeUrl).resolve(principalHref).toString();
					String homeProbeXml = """
							<?xml version="1.0" encoding="utf-8" ?>
							<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
							  <d:prop>
							    <c:calendar-home-set />
							  </d:prop>
							</d:propfind>
							""";
					HttpResponse<String> homeResp = sendWebDavRequest(principalUrl, "PROPFIND", "0", homeProbeXml, null, false);
					if (homeResp.statusCode() >= 200 && homeResp.statusCode() < 300) {
						Document homeDoc = parseXmlSecurely(homeResp.body());
						String homeHref = extractHrefInside(homeDoc, CALDAV_NS, "calendar-home-set");
						if (homeHref != null) {
							return ensureTrailingSlash(URI.create(principalUrl).resolve(homeHref).toString());
						}
					}
				}
			}
		} catch (Exception ex) {
			log.debug("CalDAV principal/calendar-home-set auto-discovery fallback triggered: {}", ex.getMessage());
		}

		return properties.resolveCalendarHomeUrl();
	}

	private static @Nullable String extractHrefInside(Document doc, String ns, String containerLocalName) {
		NodeList containers = doc.getElementsByTagNameNS(ns, containerLocalName);
		for (int i = 0; i < containers.getLength(); i++) {
			Element container = (Element) containers.item(i);
			String href = getFirstTextNS(container, DAV_NS, "href");
			if (href != null && !href.isBlank()) {
				return href.trim();
			}
		}
		return null;
	}

	private static String ensureTrailingSlash(String url) {
		return url.endsWith("/") ? url : url + "/";
	}

	public List<RemoteCalendarObject> fetchCalendarObjects(String calendarHref, String componentType) {
		String fullUrl = resolveUrl(calendarHref);
		String reportXml = """
				<?xml version="1.0" encoding="utf-8" ?>
				<c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
				  <d:prop>
				    <d:getetag />
				    <c:calendar-data />
				  </d:prop>
				  <c:filter>
				    <c:comp-filter name="VCALENDAR">
				      <c:comp-filter name="%s" />
				    </c:comp-filter>
				  </c:filter>
				</c:calendar-query>
				""".formatted(componentType);

		HttpResponse<String> response = sendWebDavRequest(fullUrl, "REPORT", "1", reportXml, null, false);
		if (response.statusCode() < 200 || response.statusCode() >= 300) {
			throw new IllegalStateException(
					"CalDAV REPORT (" + componentType + ") failed with HTTP " + response.statusCode());
		}
		return parseCalendarObjects(response.body());
	}

	public PutResult putCalendarObject(
			String objectHref,
			String icalBody,
			@Nullable String ifMatchEtag,
			boolean createOnly) {
		String fullUrl = resolveUrl(objectHref);
		HttpResponse<String> response = sendWebDavRequest(
				fullUrl, "PUT", null, icalBody, ifMatchEtag, createOnly);
		int status = response.statusCode();
		if (status == 412) {
			return new PutResult(412, null);
		}
		if (status < 200 || status >= 300) {
			throw new IllegalStateException("CalDAV PUT failed with HTTP " + status);
		}
		String newEtag = response.headers().firstValue("ETag")
				.or(() -> response.headers().firstValue("etag"))
				.map(CalDavClient::cleanEtag)
				.orElse(null);
		return new PutResult(status, newEtag);
	}

	public int deleteCalendarObject(String objectHref, @Nullable String ifMatchEtag) {
		String fullUrl = resolveUrl(objectHref);
		HttpResponse<String> response = sendWebDavRequest(fullUrl, "DELETE", null, "", ifMatchEtag, false);
		int status = response.statusCode();
		if (status == 412 && ifMatchEtag != null && !ifMatchEtag.isBlank()) {
			response = sendWebDavRequest(fullUrl, "DELETE", null, "", null, false);
			status = response.statusCode();
		}
		if (status == 404) {
			return 404;
		}
		if (status < 200 || status >= 300) {
			throw new IllegalStateException("CalDAV DELETE failed with HTTP " + status);
		}
		return status;
	}

	private HttpResponse<String> sendWebDavRequest(
			String url,
			String method,
			@Nullable String depth,
			String body,
			@Nullable String ifMatchEtag,
			boolean createOnly) {
		String rawCreds = properties.getUsername() + ":" + properties.getPassword();
		String basicAuth = "Basic " + Base64.getEncoder().encodeToString(rawCreds.getBytes(StandardCharsets.UTF_8));

		HttpRequest.Builder builder = HttpRequest.newBuilder()
				.uri(URI.create(url))
				.timeout(Duration.ofSeconds(30))
				.header("Authorization", basicAuth);

		if ("PUT".equals(method)) {
			builder.header("Content-Type", "text/calendar; charset=utf-8");
		} else if (!"DELETE".equals(method)) {
			builder.header("Content-Type", "application/xml; charset=utf-8");
		}
		if (depth != null) {
			builder.header("Depth", depth);
		}
		if (createOnly) {
			builder.header("If-None-Match", "*");
		} else if (ifMatchEtag != null && !ifMatchEtag.isBlank()) {
			String quoted = ifMatchEtag.startsWith("\"") ? ifMatchEtag : "\"" + ifMatchEtag + "\"";
			builder.header("If-Match", quoted);
		}

		if ("DELETE".equals(method)) {
			builder.DELETE();
		} else {
			builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
		}
		try {
			return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		} catch (IOException ex) {
			throw new IllegalStateException("CalDAV request failed (" + method + " " + url + "): " + ex.getMessage(), ex);
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("CalDAV request interrupted.", ex);
		}
	}

	String resolveUrl(String href) {
		if (href.startsWith("http://") || href.startsWith("https://")) {
			return href;
		}
		URI home = URI.create(properties.resolveCalendarHomeUrl());
		return home.resolve(href).toString();
	}

	List<DiscoveredCalendar> parseDiscoveredCalendars(URI homeUri, String xmlBody) {
		Document doc = parseXmlSecurely(xmlBody);
		NodeList responses = doc.getElementsByTagNameNS(DAV_NS, "response");
		List<DiscoveredCalendar> calendars = new ArrayList<>();

		String homePath = normalizePath(homeUri.getPath());

		for (int i = 0; i < responses.getLength(); i++) {
			Element respEl = (Element) responses.item(i);
			String href = getFirstTextNS(respEl, DAV_NS, "href");
			if (href == null || href.isBlank()) {
				continue;
			}
			String normalizedHref = href.trim();
			// Skip home collection itself and Nextcloud trashbin / inbox / outbox
			String respPath = normalizePath(URI.create(normalizedHref).getPath());
			if (respPath.equals(homePath)) {
				continue;
			}
			String lowerPath = respPath.toLowerCase(Locale.ROOT);
			if (lowerPath.contains("/trashbin") || lowerPath.endsWith("/inbox/") || lowerPath.endsWith("/outbox/")) {
				continue;
			}

			// Must be a calendar resource type (<c:calendar/> inside <d:resourcetype>)
			NodeList calTypeNodes = respEl.getElementsByTagNameNS(CALDAV_NS, "calendar");
			if (calTypeNodes.getLength() == 0) {
				continue;
			}

			String displayName = getFirstTextNS(respEl, DAV_NS, "displayname");
			if (displayName == null || displayName.isBlank()) {
				displayName = deriveNameFromHref(normalizedHref);
			}
			String ctag = getFirstTextNS(respEl, CS_NS, "getctag");
			String color = normalizeColor(getFirstTextNS(respEl, APPLE_NS, "calendar-color"));

			boolean supportsEvents = false;
			boolean supportsTasks = false;
			NodeList comps = respEl.getElementsByTagNameNS(CALDAV_NS, "comp");
			for (int c = 0; c < comps.getLength(); c++) {
				Element compEl = (Element) comps.item(c);
				String name = compEl.getAttribute("name");
				if ("VEVENT".equalsIgnoreCase(name)) {
					supportsEvents = true;
				} else if ("VTODO".equalsIgnoreCase(name)) {
					supportsTasks = true;
				}
			}
			// Per RFC 4791, if supported-calendar-component-set is omitted, all components are supported
			if (comps.getLength() == 0) {
				supportsEvents = true;
				supportsTasks = true;
			}

			String canonicalHref = normalizedHref.endsWith("/") ? normalizedHref : normalizedHref + "/";
			calendars.add(new DiscoveredCalendar(
					canonicalHref,
					displayName.trim(),
					color,
					ctag != null ? ctag.trim() : null,
					supportsEvents,
					supportsTasks));
		}

		log.info("Discovered {} CalDAV calendar(s) from {}", calendars.size(), homeUri);
		return calendars;
	}

	List<RemoteCalendarObject> parseCalendarObjects(String xmlBody) {
		Document doc = parseXmlSecurely(xmlBody);
		NodeList responses = doc.getElementsByTagNameNS(DAV_NS, "response");
		List<RemoteCalendarObject> objects = new ArrayList<>();

		for (int i = 0; i < responses.getLength(); i++) {
			Element respEl = (Element) responses.item(i);
			String href = getFirstTextNS(respEl, DAV_NS, "href");
			String ical = getFirstTextNS(respEl, CALDAV_NS, "calendar-data");
			String etag = cleanEtag(getFirstTextNS(respEl, DAV_NS, "getetag"));
			if (href != null && !href.isBlank() && ical != null && !ical.isBlank()) {
				objects.add(new RemoteCalendarObject(href.trim(), etag, normalizeIcalLineEndings(ical)));
			}
		}
		return objects;
	}

	private static Document parseXmlSecurely(String xml) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(true);
			factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
			factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
			factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
			factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
			DocumentBuilder builder = factory.newDocumentBuilder();
			return builder.parse(new InputSource(new StringReader(xml)));
		} catch (Exception ex) {
			throw new IllegalStateException("Failed to parse CalDAV XML response: " + ex.getMessage(), ex);
		}
	}

	private static @Nullable String getFirstTextNS(Element parent, String ns, String localName) {
		NodeList list = parent.getElementsByTagNameNS(ns, localName);
		if (list.getLength() == 0) {
			return null;
		}
		String text = list.item(0).getTextContent();
		return text != null ? text : null;
	}

	private static @Nullable String cleanEtag(@Nullable String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		if (trimmed.startsWith("W/")) {
			trimmed = trimmed.substring(2).trim();
		}
		if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
			trimmed = trimmed.substring(1, trimmed.length() - 1);
		}
		return trimmed.isEmpty() ? null : trimmed;
	}

	private static @Nullable String normalizeColor(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String c = raw.trim();
		// Apple/Nextcloud sometimes returns 8-digit hex (#RRGGBBAA); keep #RRGGBB for CSS compatibility
		if (c.startsWith("#") && c.length() == 9) {
			return c.substring(0, 7);
		}
		return c;
	}

	private static String normalizeIcalLineEndings(String rawIcal) {
		// XML 1.0 §2.11 normalizes CRLF to LF inside <c:calendar-data>; restore RFC 5545 CRLF
		return rawIcal.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\r\n");
	}

	private static String normalizePath(@Nullable String path) {
		if (path == null || path.isEmpty()) {
			return "/";
		}
		return path.endsWith("/") ? path : path + "/";
	}

	private static String deriveNameFromHref(String href) {
		String trimmed = href.endsWith("/") ? href.substring(0, href.length() - 1) : href;
		int idx = trimmed.lastIndexOf('/');
		return idx >= 0 && idx < trimmed.length() - 1 ? trimmed.substring(idx + 1) : trimmed;
	}
}
