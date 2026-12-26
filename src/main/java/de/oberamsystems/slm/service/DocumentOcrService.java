package de.oberamsystems.slm.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

import de.oberamsystems.slm.model.DocumentCategory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Multi-tier pure-Java PDF + OCR + Vision-LLM extraction engine (ADR 056):
 * <ul>
 *   <li>Step 1: Digital PDF embedded text via Apache PDFBox</li>
 *   <li>Step 2: Scanned PDF rasterization via PDFRenderer (200 DPI PNG)</li>
 *   <li>Step 3a: Optional local {@code tesseract} CLI ({@code deu+eng})</li>
 *   <li>Step 3b: Optional local {@code paddleocr} CLI (if on {@code $PATH})</li>
 *   <li>Step 4: Structured JSON extraction via Spring AI {@link ChatModel} (text or multimodal Vision)</li>
 *   <li>Step 5: Deterministic German/English regex fallback when LLM is disabled/unavailable</li>
 * </ul>
 */
@Service
public class DocumentOcrService {

	private static final Logger log = LoggerFactory.getLogger(DocumentOcrService.class);
	private static final int SPARSE_TEXT_CHARS_PER_PAGE = 80;
	private static final int MIN_OCR_USEFUL_CHARS = 40;
	private static final int MAX_PROMPT_CHARS = 24_000;
	private static final Pattern GERMAN_DATE = Pattern.compile("\\b(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})\\b");
	private static final Pattern ISO_DATE = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
	private static final Pattern RECEIPT_TOTAL = Pattern.compile(
			"(?i)(?:summe|gesamt(?:betrag)?|zu\\s+zahlen|total|endbetrag|betrag|eur)\\s*:?\\s*(?:€|eur)?\\s*(\\d{1,6}[.,]\\d{2})");
	private static final Pattern RECEIPT_VAT = Pattern.compile(
			"(?i)(?:mwst|ust|vat|mehrwertsteuer)[^\\d\\n]{0,20}(?:(\\d{1,2})\\s*%[^\\d\\n]{0,20})?(\\d{1,5}[.,]\\d{2})");
	private static final Pattern LAB_LINE = Pattern.compile(
			"^\\s*([A-Za-zÄÖÜäöüß0-9][A-Za-zÄÖÜäöüß0-9\\s\\-(),/]{1,48}?)\\s+([<>]?\\s*\\d+(?:[.,]\\d+)?)\\s+([A-Za-zµμ/%°^0-9]+(?:/[A-Za-z0-9µμ]+)*)(?:\\s*(?:\\(|\\[|Ref\\.?\\s*:?)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:-|–|bis)\\s*(\\d+(?:[.,]\\d+)?)\\s*[\\)\\]]?)?.*$");
	private static final Pattern PADDLE_V2_TEXT = Pattern.compile("\\('([^']+)'\\s*,\\s*0?\\.\\d+\\)");

	public record TextExtraction(
			String text,
			List<byte[]> renderedPngPages,
			String sourceMode) {
	}

	public record ExtractedVaultMetadata(
			@Nullable String title,
			@Nullable DocumentCategory category,
			@Nullable String issuer,
			@Nullable LocalDate documentDate,
			@Nullable LocalDate expiryDate,
			@Nullable String tags,
			String extractedText,
			String extractionMode) {
	}

	public record ExtractedLabItem(
			String analyteName,
			@Nullable String category,
			@Nullable BigDecimal numericValue,
			@Nullable String valueText,
			@Nullable String unit,
			@Nullable BigDecimal referenceMin,
			@Nullable BigDecimal referenceMax,
			@Nullable String referenceText,
			@Nullable String flag,
			@Nullable String doseTiming,
			@Nullable BigDecimal hoursSinceLastDose,
			@Nullable String matchedMedicationName) {
	}

	public record ExtractedLabReport(
			@Nullable String labName,
			@Nullable LocalDate reportDate,
			List<ExtractedLabItem> items,
			String extractedText,
			String extractionMode) {
	}

	public record ExtractedReceiptLineItem(
			String description,
			@Nullable BigDecimal quantity,
			@Nullable BigDecimal unitPrice,
			@Nullable BigDecimal lineTotal) {
	}

	public record ExtractedReceipt(
			@Nullable String merchantName,
			@Nullable LocalDate receiptDate,
			String currency,
			@Nullable BigDecimal totalAmount,
			@Nullable BigDecimal vatAmount,
			@Nullable BigDecimal vatRatePct,
			List<ExtractedReceiptLineItem> lineItems,
			String suggestedTargetDomain,
			String extractedText,
			String extractionMode) {
	}

	private final ObjectMapper objectMapper;
	private final boolean visionEnabled;
	private final String visionModel;
	private final boolean tesseractEnabled;
	private final String tesseractCmd;
	private final boolean paddleOcrEnabled;
	private final String paddleOcrCmd;
	private final String paddleOcrLang;
	private final int maxPages;

	@Autowired(required = false)
	private @Nullable ObjectProvider<ChatModel> chatModelProvider;

	private @Nullable ChatModel chatModelOverride;

	@Autowired
	public DocumentOcrService(
			ObjectMapper objectMapper,
			@Value("${slm.ocr.vision-enabled:true}") boolean visionEnabled,
			@Value("${slm.ocr.vision-model:}") String visionModel,
			@Value("${slm.ocr.tesseract-enabled:true}") boolean tesseractEnabled,
			@Value("${slm.ocr.tesseract-cmd:tesseract}") String tesseractCmd,
			@Value("${slm.ocr.paddleocr-enabled:true}") boolean paddleOcrEnabled,
			@Value("${slm.ocr.paddleocr-cmd:paddleocr}") String paddleOcrCmd,
			@Value("${slm.ocr.paddleocr-lang:german}") String paddleOcrLang,
			@Value("${slm.ocr.max-pages:10}") int maxPages) {
		this.objectMapper = objectMapper;
		this.visionEnabled = visionEnabled;
		this.visionModel = visionModel != null ? visionModel.trim() : "";
		this.tesseractEnabled = tesseractEnabled;
		this.tesseractCmd = tesseractCmd != null ? tesseractCmd.trim() : "tesseract";
		this.paddleOcrEnabled = paddleOcrEnabled;
		this.paddleOcrCmd = paddleOcrCmd != null ? paddleOcrCmd.trim() : "paddleocr";
		this.paddleOcrLang = paddleOcrLang != null && !paddleOcrLang.isBlank() ? paddleOcrLang.trim() : "german";
		this.maxPages = Math.max(1, maxPages);
	}

	void setChatModelOverride(@Nullable ChatModel chatModelOverride) {
		this.chatModelOverride = chatModelOverride;
	}

	/**
	 * Runs Steps 1 -> 2 -> 3a (Tesseract) -> 3b (PaddleOCR) to obtain best available text
	 * and rendered PNG pages for optional Vision-LLM processing.
	 */
	public TextExtraction extractTextAndImages(byte[] bytes, String contentType, String filename) throws IOException {
		boolean isPdf = (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf"))
				|| (filename != null && filename.toLowerCase(Locale.ROOT).endsWith(".pdf"));

		StringBuilder collectedText = new StringBuilder();
		List<byte[]> images = new ArrayList<>();
		String sourceMode = "PDF_TEXT";

		if (isPdf) {
			try (PDDocument doc = Loader.loadPDF(bytes)) {
				int pageCount = doc.getNumberOfPages();
				PDFTextStripper stripper = new PDFTextStripper();
				stripper.setStartPage(1);
				stripper.setEndPage(Math.min(pageCount, maxPages));
				String pdfText = stripper.getText(doc);
				if (pdfText != null) {
					collectedText.append(pdfText.trim());
				}
				int nonWs = countNonWhitespace(collectedText.toString());
				int expectedMin = Math.max(1, Math.min(pageCount, maxPages)) * SPARSE_TEXT_CHARS_PER_PAGE;
				if (nonWs < expectedMin) {
					PDFRenderer renderer = new PDFRenderer(doc);
					int limit = Math.min(pageCount, maxPages);
					for (int i = 0; i < limit; i++) {
						BufferedImage bim = renderer.renderImageWithDPI(i, 200f, ImageType.RGB);
						ByteArrayOutputStream baos = new ByteArrayOutputStream();
						ImageIO.write(bim, "png", baos);
						images.add(baos.toByteArray());
					}
				}
			}
		} else {
			images.add(bytes);
			sourceMode = "IMAGE";
		}

		// Step 3a (Tesseract) & Step 3b (PaddleOCR) if text is sparse and we have images
		if (!images.isEmpty() && countNonWhitespace(collectedText.toString()) < MIN_OCR_USEFUL_CHARS) {
			String tessText = runTesseractOnImages(images);
			if (countNonWhitespace(tessText) >= MIN_OCR_USEFUL_CHARS) {
				collectedText.setLength(0);
				collectedText.append(tessText.trim());
				sourceMode = "TESSERACT";
			} else {
				String paddleText = runPaddleOcrOnImages(images);
				if (countNonWhitespace(paddleText) >= MIN_OCR_USEFUL_CHARS) {
					collectedText.setLength(0);
					collectedText.append(paddleText.trim());
					sourceMode = "PADDLEOCR";
				}
			}
		}

		return new TextExtraction(collectedText.toString(), images, sourceMode);
	}

	public ExtractedVaultMetadata extractVaultMetadata(
			byte[] bytes, String contentType, String filename, boolean useAi) throws IOException {
		TextExtraction ex = extractTextAndImages(bytes, contentType, filename);
		if (useAi) {
			String systemPrompt = """
					You are a document archivist for a German/English personal document vault.
					Extract structured metadata from the provided document.
					Respond ONLY with valid JSON matching:
					{
					  "title": "concise human-readable title",
					  "category": "WARRANTY|INSURANCE|UNIVERSITY_CERTIFICATE|VEHICLE_PAPER|MEDICAL_LAB|ID_PASSPORT|CONTRACT_DOC|RECEIPT_INVOICE|TAX_RECORD|OTHER",
					  "issuer": "organization or sender name or null",
					  "documentDate": "YYYY-MM-DD or null",
					  "expiryDate": "YYYY-MM-DD or null",
					  "tags": "comma,separated,short,tags"
					}
					""";
			String userText = "Filename: " + filename + "\n\nExtracted text:\n" + truncate(ex.text(), MAX_PROMPT_CHARS);
			AiCallResult ai = invokeLlm(systemPrompt, userText, ex.renderedPngPages(), contentType, ex.sourceMode());
			if (ai != null) {
				try {
					JsonNode root = parseJsonObject(ai.content());
					DocumentCategory cat = parseEnum(DocumentCategory.class, textOrNull(root, "category"));
					return new ExtractedVaultMetadata(
							textOrNull(root, "title"),
							cat,
							textOrNull(root, "issuer"),
							parseLocalDate(textOrNull(root, "documentDate")),
							parseLocalDate(textOrNull(root, "expiryDate")),
							textOrNull(root, "tags"),
							ex.text(),
							ai.mode());
				} catch (Exception parseEx) {
					log.warn("Failed to parse LLM vault metadata JSON for '{}': {}", filename, parseEx.getMessage());
				}
			}
		}
		return fallbackVaultMetadata(ex.text(), filename);
	}

	public ExtractedLabReport extractLabReport(
			byte[] bytes,
			String contentType,
			String filename,
			List<String> activeMedicationNames,
			boolean useAi) throws IOException {
		TextExtraction ex = extractTextAndImages(bytes, contentType, filename);
		if (useAi) {
			String medsHint = activeMedicationNames.isEmpty()
					? "None"
					: String.join(", ", activeMedicationNames);
			String systemPrompt = """
					You are a clinical medical lab report parser (German & English).
					Parse ALL lab biomarkers AND therapeutic drug levels (Medikamentenspiegel / TDM, e.g. Lithium, Tacrolimus, Valproat, Lamotrigin, Carbamazepin, Digoxin, Gentamicin, Vancomycin, etc.).
					Pay special attention to:
					- German decimal commas (convert 12,4 -> 12.4)
					- Drug levels: set category="DRUG_LEVEL", detect doseTiming ("TROUGH" for Talspiegel/vor Einnahme, "PEAK" for Spitzenspiegel, "STEADY_STATE", "RANDOM", or "NOT_APPLICABLE"), hoursSinceLastDose if stated, and match against active medications if applicable.
					- Reference or therapeutic target range (referenceMin, referenceMax, referenceText).
					- Flag: LOW, NORMAL, HIGH, CRITICAL_LOW, CRITICAL_HIGH, SUBTHERAPEUTIC, THERAPEUTIC, SUPRATHERAPEUTIC, UNKNOWN.
					Respond ONLY with valid JSON:
					{
					  "labName": "string or null",
					  "reportDate": "YYYY-MM-DD or null",
					  "results": [
					    {
					      "analyteName": "string",
					      "category": "BLOOD_PANEL|VITAMINS_MINERALS|HORMONES_THYROID|METABOLIC_LIPIDS|LIVER_KIDNEY|INFLAMMATION|DRUG_LEVEL|URINE_OTHER",
					      "numericValue": 12.4,
					      "valueText": "string or null",
					      "unit": "string or null",
					      "referenceMin": 10.0,
					      "referenceMax": 30.0,
					      "referenceText": "string or null",
					      "flag": "NORMAL",
					      "doseTiming": "NOT_APPLICABLE|TROUGH|PEAK|RANDOM|STEADY_STATE",
					      "hoursSinceLastDose": null,
					      "matchedMedicationName": "string or null"
					    }
					  ]
					}
					""";
			String userText = "Filename: " + filename
					+ "\nActive medications: " + medsHint
					+ "\n\nLab Report Text:\n" + truncate(ex.text(), MAX_PROMPT_CHARS);
			AiCallResult ai = invokeLlm(systemPrompt, userText, ex.renderedPngPages(), contentType, ex.sourceMode());
			if (ai != null) {
				try {
					JsonNode root = parseJsonObject(ai.content());
					List<ExtractedLabItem> items = new ArrayList<>();
					JsonNode arr = root.get("results");
					if (arr != null && arr.isArray()) {
						for (JsonNode n : arr) {
							String name = textOrNull(n, "analyteName");
							if (name == null || name.isBlank()) {
								continue;
							}
							items.add(new ExtractedLabItem(
									name,
									textOrNull(n, "category"),
									decimalOrNull(n, "numericValue"),
									textOrNull(n, "valueText"),
									textOrNull(n, "unit"),
									decimalOrNull(n, "referenceMin"),
									decimalOrNull(n, "referenceMax"),
									textOrNull(n, "referenceText"),
									textOrNull(n, "flag"),
									textOrNull(n, "doseTiming"),
									decimalOrNull(n, "hoursSinceLastDose"),
									textOrNull(n, "matchedMedicationName")));
						}
					}
					if (!items.isEmpty()) {
						return new ExtractedLabReport(
								textOrNull(root, "labName"),
								parseLocalDate(textOrNull(root, "reportDate")),
								items,
								ex.text(),
								ai.mode());
					}
				} catch (Exception parseEx) {
					log.warn("Failed to parse LLM lab report JSON for '{}': {}", filename, parseEx.getMessage());
				}
			}
		}
		return fallbackLabReport(ex.text(), activeMedicationNames);
	}

	public ExtractedReceipt extractReceipt(
			byte[] bytes, String contentType, String filename, boolean useAi) throws IOException {
		TextExtraction ex = extractTextAndImages(bytes, contentType, filename);
		if (useAi) {
			String systemPrompt = """
					You are a German/English receipt and invoice parser for personal double-entry accounting.
					Extract merchant name, receipt date, currency, grand total, VAT amount/rate, line items, and whether this is a standard accounting receipt, fuel station refueling, or car maintenance/expense.
					Respond ONLY with valid JSON:
					{
					  "merchantName": "string",
					  "receiptDate": "YYYY-MM-DD or null",
					  "currency": "EUR",
					  "totalAmount": 42.90,
					  "vatAmount": 6.85,
					  "vatRatePct": 19.0,
					  "suggestedTargetDomain": "ACCOUNTING|REFUELING|CAR_EXPENSE",
					  "lineItems": [
					    { "description": "string", "quantity": 1, "unitPrice": 42.90, "lineTotal": 42.90 }
					  ]
					}
					""";
			String userText = "Filename: " + filename + "\n\nReceipt Text:\n" + truncate(ex.text(), MAX_PROMPT_CHARS);
			AiCallResult ai = invokeLlm(systemPrompt, userText, ex.renderedPngPages(), contentType, ex.sourceMode());
			if (ai != null) {
				try {
					JsonNode root = parseJsonObject(ai.content());
					List<ExtractedReceiptLineItem> lineItems = new ArrayList<>();
					JsonNode arr = root.get("lineItems");
					if (arr != null && arr.isArray()) {
						for (JsonNode n : arr) {
							String desc = textOrNull(n, "description");
							if (desc != null && !desc.isBlank()) {
								lineItems.add(new ExtractedReceiptLineItem(
										desc,
										decimalOrNull(n, "quantity"),
										decimalOrNull(n, "unitPrice"),
										decimalOrNull(n, "lineTotal")));
							}
						}
					}
					String domain = textOrNull(root, "suggestedTargetDomain");
					if (domain == null || (!domain.equals("REFUELING") && !domain.equals("CAR_EXPENSE"))) {
						domain = "ACCOUNTING";
					}
					String currency = textOrNull(root, "currency");
					return new ExtractedReceipt(
							textOrNull(root, "merchantName"),
							parseLocalDate(textOrNull(root, "receiptDate")),
							currency != null && !currency.isBlank() ? currency.toUpperCase(Locale.ROOT) : "EUR",
							decimalOrNull(root, "totalAmount"),
							decimalOrNull(root, "vatAmount"),
							decimalOrNull(root, "vatRatePct"),
							lineItems,
							domain,
							ex.text(),
							ai.mode());
				} catch (Exception parseEx) {
					log.warn("Failed to parse LLM receipt JSON for '{}': {}", filename, parseEx.getMessage());
				}
			}
		}
		return fallbackReceipt(ex.text(), filename);
	}

	// ---- Step 3a (Tesseract) & Step 3b (PaddleOCR) ----

	private String runTesseractOnImages(List<byte[]> images) {
		if (!tesseractEnabled || !isCommandOnPath(tesseractCmd)) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (byte[] img : images) {
			Path tmp = null;
			try {
				tmp = Files.createTempFile("slm-tess-", ".png");
				Files.write(tmp, img);
				String out = execCli(List.of(tesseractCmd, tmp.toString(), "stdout", "-l", "deu+eng"), 90);
				if (!out.isBlank()) {
					if (!sb.isEmpty()) {
						sb.append("\n\n");
					}
					sb.append(out.trim());
				}
			} catch (Exception ex) {
				log.debug("Tesseract OCR failed: {}", ex.getMessage());
			} finally {
				deleteQuietly(tmp);
			}
		}
		return sb.toString();
	}

	private String runPaddleOcrOnImages(List<byte[]> images) {
		if (!paddleOcrEnabled || !isCommandOnPath(paddleOcrCmd)) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (byte[] img : images) {
			Path tmp = null;
			try {
				tmp = Files.createTempFile("slm-paddle-", ".png");
				Files.write(tmp, img);
				// Try PaddleOCR v3 CLI first (`paddleocr ocr -i <file> --lang <lang>`)
				String raw = execCli(List.of(paddleOcrCmd, "ocr", "-i", tmp.toString(), "--lang", paddleOcrLang), 120);
				String parsed = parsePaddleOcrOutput(raw);
				if (countNonWhitespace(parsed) < MIN_OCR_USEFUL_CHARS) {
					// Fallback to PaddleOCR v2 CLI (`paddleocr --image_dir <file> --lang <lang> --use_angle_cls true`)
					String rawV2 = execCli(List.of(
							paddleOcrCmd, "--image_dir", tmp.toString(), "--lang", paddleOcrLang, "--use_angle_cls", "true"), 120);
					String parsedV2 = parsePaddleOcrOutput(rawV2);
					if (countNonWhitespace(parsedV2) > countNonWhitespace(parsed)) {
						parsed = parsedV2;
					}
				}
				if (!parsed.isBlank()) {
					if (!sb.isEmpty()) {
						sb.append("\n\n");
					}
					sb.append(parsed.trim());
				}
			} catch (Exception ex) {
				log.debug("PaddleOCR CLI failed: {}", ex.getMessage());
			} finally {
				deleteQuietly(tmp);
			}
		}
		return sb.toString();
	}

	/**
	 * Parses recognized text lines from both PaddleOCR v2 tuple logs (`('Text', 0.99)`)
	 * and PaddleOCR v3 `rec_texts` / plain line output.
	 */
	public static String parsePaddleOcrOutput(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		List<String> extracted = new ArrayList<>();
		Matcher v2 = PADDLE_V2_TEXT.matcher(raw);
		while (v2.find()) {
			String token = v2.group(1).trim();
			if (!token.isEmpty()) {
				extracted.add(token);
			}
		}
		if (!extracted.isEmpty()) {
			return String.join("\n", extracted);
		}
		// PaddleOCR v3 JSON/dict output containing rec_texts: ['line1', 'line2']
		int idx = raw.indexOf("rec_texts");
		if (idx >= 0) {
			int open = raw.indexOf('[', idx);
			int close = raw.indexOf(']', open);
			if (open >= 0 && close > open) {
				String inside = raw.substring(open + 1, close);
				Matcher m = Pattern.compile("['\"]([^'\"]+)['\"]").matcher(inside);
				while (m.find()) {
					String token = m.group(1).trim();
					if (!token.isEmpty()) {
						extracted.add(token);
					}
				}
				if (!extracted.isEmpty()) {
					return String.join("\n", extracted);
				}
			}
		}
		// Plain output fallback (skip ppocr/INFO diagnostic log lines)
		StringBuilder plain = new StringBuilder();
		for (String line : raw.split("\\R", -1)) {
			String trimmed = line.trim();
			if (trimmed.isEmpty() || trimmed.startsWith("[") || trimmed.contains("ppocr INFO")
					|| trimmed.contains("ppocr WARNING") || trimmed.contains("ppocr DEBUG")) {
				continue;
			}
			if (!plain.isEmpty()) {
				plain.append('\n');
			}
			plain.append(trimmed);
		}
		return plain.toString();
	}

	private static boolean isCommandOnPath(String command) {
		if (command == null || command.isBlank()) {
			return false;
		}
		Path direct = Path.of(command);
		if (direct.isAbsolute()) {
			return Files.isExecutable(direct);
		}
		String pathEnv = System.getenv("PATH");
		if (pathEnv == null || pathEnv.isBlank()) {
			return false;
		}
		for (String dir : pathEnv.split(java.io.File.pathSeparator, -1)) {
			if (dir.isBlank()) {
				continue;
			}
			Path candidate = Path.of(dir, command);
			if (Files.isExecutable(candidate)) {
				return true;
			}
		}
		return false;
	}

	private static String execCli(List<String> cmd, int timeoutSeconds) throws IOException, InterruptedException {
		ProcessBuilder pb = new ProcessBuilder(cmd);
		pb.redirectErrorStream(true);
		Process proc = pb.start();
		byte[] outBytes;
		try (var in = proc.getInputStream()) {
			outBytes = in.readAllBytes();
		}
		boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS);
		if (!finished) {
			proc.destroyForcibly();
			return "";
		}
		return new String(outBytes, StandardCharsets.UTF_8);
	}

	// ---- Step 4: Spring AI ChatModel Invocation ----

	private record AiCallResult(String content, String mode) {
	}

	private @Nullable AiCallResult invokeLlm(
			String systemPrompt,
			String userText,
			List<byte[]> images,
			@Nullable String originalContentType,
			String textSourceMode) {
		ChatModel chatModel = resolveChatModel();
		if (chatModel == null) {
			return null;
		}
		boolean attachMedia = visionEnabled && !images.isEmpty()
				&& countNonWhitespace(userText) < 400; // attach images when OCR text is empty/sparse
		try {
			UserMessage userMessage;
			String resolvedMode;
			if (attachMedia) {
				MimeType mime = (originalContentType != null && originalContentType.startsWith("image/"))
						? MimeTypeUtils.parseMimeType(originalContentType)
						: MimeTypeUtils.IMAGE_PNG;
				List<Media> mediaList = new ArrayList<>();
				int maxMedia = Math.min(images.size(), 4);
				for (int i = 0; i < maxMedia; i++) {
					mediaList.add(new Media(mime, new ByteArrayResource(images.get(i))));
				}
				userMessage = UserMessage.builder().text(userText).media(mediaList).build();
				resolvedMode = "VISION_LLM";
			} else {
				userMessage = new UserMessage(userText);
				resolvedMode = switch (textSourceMode) {
					case "TESSERACT" -> "TESSERACT_AI";
					case "PADDLEOCR" -> "PADDLEOCR_AI";
					default -> "PDF_TEXT_AI";
				};
			}

			Prompt prompt;
			if (attachMedia && !visionModel.isBlank()) {
				OpenAiChatOptions opts = OpenAiChatOptions.builder().model(visionModel).build();
				prompt = new Prompt(List.of(new SystemMessage(systemPrompt), userMessage), opts);
			} else {
				prompt = new Prompt(List.of(new SystemMessage(systemPrompt), userMessage));
			}

			ChatResponse response = chatModel.call(prompt);
			if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
				return null;
			}
			String content = response.getResult().getOutput().getText();
			if (content == null || content.isBlank()) {
				return null;
			}
			return new AiCallResult(content, resolvedMode);
		} catch (Exception ex) {
			log.warn("LLM document extraction failed (falling back to deterministic parser): {}",
					LearningPlanGeneratorService.describeException(ex));
			return null;
		}
	}

	private @Nullable ChatModel resolveChatModel() {
		if (chatModelOverride != null) {
			return chatModelOverride;
		}
		return chatModelProvider != null ? chatModelProvider.getIfAvailable() : null;
	}

	// ---- Step 5: Deterministic German / English Regex Fallbacks ----

	public static ExtractedVaultMetadata fallbackVaultMetadata(String text, String filename) {
		String lower = (filename + " " + text).toLowerCase(Locale.ROOT);
		DocumentCategory cat = DocumentCategory.OTHER;
		if (lower.contains("labor") || lower.contains("befund") || lower.contains("blutbild") || lower.contains("spiegel")) {
			cat = DocumentCategory.MEDICAL_LAB;
		} else if (lower.contains("garantie") || lower.contains("warranty")) {
			cat = DocumentCategory.WARRANTY;
		} else if (lower.contains("versicherung") || lower.contains("police") || lower.contains("insurance")) {
			cat = DocumentCategory.INSURANCE;
		} else if (lower.contains("tüv") || lower.contains("hu/au") || lower.contains("fahrzeugschein") || lower.contains("kfz")) {
			cat = DocumentCategory.VEHICLE_PAPER;
		} else if (lower.contains("zeugnis") || lower.contains("urkunde") || lower.contains("immatrikulation") || lower.contains("ects")) {
			cat = DocumentCategory.UNIVERSITY_CERTIFICATE;
		} else if (lower.contains("rechnung") || lower.contains("quittung") || lower.contains("kassenbon") || lower.contains("invoice")) {
			cat = DocumentCategory.RECEIPT_INVOICE;
		} else if (lower.contains("vertrag") || lower.contains("contract")) {
			cat = DocumentCategory.CONTRACT_DOC;
		}
		LocalDate docDate = findFirstDate(text);
		String firstNonEmpty = firstMeaningfulLine(text);
		String title = firstNonEmpty != null && firstNonEmpty.length() <= 80
				? firstNonEmpty
				: filename.replaceAll("\\.[^.]+$", "");
		return new ExtractedVaultMetadata(title, cat, null, docDate, null, null, text, "REGEX_FALLBACK");
	}

	public static ExtractedLabReport fallbackLabReport(String text, List<String> activeMedications) {
		List<ExtractedLabItem> items = new ArrayList<>();
		String labName = null;
		LocalDate reportDate = findFirstDate(text);

		for (String rawLine : text.split("\\R", -1)) {
			String line = rawLine.trim();
			if (line.isEmpty()) {
				continue;
			}
			String lowerLine = line.toLowerCase(Locale.ROOT);
			if (labName == null && (lowerLine.contains("labor") || lowerLine.contains("synlab")
					|| lowerLine.contains("bioscientia") || lowerLine.contains("mvz"))) {
				labName = line.length() > 80 ? line.substring(0, 80) : line;
			}
			Matcher m = LAB_LINE.matcher(line);
			if (!m.matches()) {
				continue;
			}
			String name = m.group(1).trim();
			if (name.length() < 2 || name.matches("^\\d+$")
					|| name.toLowerCase(Locale.ROOT).startsWith("datum")
					|| name.toLowerCase(Locale.ROOT).startsWith("geb")
					|| name.toLowerCase(Locale.ROOT).startsWith("seite")) {
				continue;
			}
			String rawVal = m.group(2).replace(" ", "");
			String unit = m.group(3).trim();
			BigDecimal numVal = parseGermanDecimal(rawVal.replace("<", "").replace(">", ""));
			BigDecimal refMin = parseGermanDecimal(m.group(4));
			BigDecimal refMax = parseGermanDecimal(m.group(5));
			String refText = (refMin != null && refMax != null) ? (refMin.toPlainString() + " - " + refMax.toPlainString()) : null;

			boolean isDrug = lowerLine.contains("spiegel") || lowerLine.contains("talspiegel")
					|| lowerLine.contains("spitzenspiegel") || lowerLine.contains("tdm")
					|| lowerLine.contains("lithium") || lowerLine.contains("tacrolimus")
					|| lowerLine.contains("valproat") || lowerLine.contains("lamotrigin")
					|| lowerLine.contains("carbamazepin") || lowerLine.contains("vancomycin")
					|| matchesAnyMedication(name, activeMedications) != null;

			String category = isDrug ? "DRUG_LEVEL" : inferLabCategory(name);
			String doseTiming = "NOT_APPLICABLE";
			if (isDrug) {
				if (lowerLine.contains("talspiegel") || lowerLine.contains("trough") || lowerLine.contains("vor einnahme")) {
					doseTiming = "TROUGH";
				} else if (lowerLine.contains("spitzenspiegel") || lowerLine.contains("peak")) {
					doseTiming = "PEAK";
				} else if (lowerLine.contains("steady")) {
					doseTiming = "STEADY_STATE";
				} else {
					doseTiming = "RANDOM";
				}
			}
			String matchedMed = matchesAnyMedication(name, activeMedications);
			items.add(new ExtractedLabItem(
					name,
					category,
					numVal,
					rawVal.startsWith("<") || rawVal.startsWith(">") ? rawVal : null,
					unit,
					refMin,
					refMax,
					refText,
					null,
					doseTiming,
					null,
					matchedMed));
		}
		return new ExtractedLabReport(labName, reportDate, items, text, "REGEX_FALLBACK");
	}

	public static ExtractedReceipt fallbackReceipt(String text, String filename) {
		String merchant = firstMeaningfulLine(text);
		if (merchant == null || merchant.isBlank()) {
			merchant = filename.replaceAll("\\.[^.]+$", "");
		}
		LocalDate date = findFirstDate(text);
		BigDecimal total = null;
		Matcher tm = RECEIPT_TOTAL.matcher(text);
		while (tm.find()) {
			BigDecimal candidate = parseGermanDecimal(tm.group(1));
			if (candidate != null && (total == null || candidate.compareTo(total) >= 0)) {
				total = candidate.setScale(2, RoundingMode.HALF_UP);
			}
		}
		BigDecimal vatRate = null;
		BigDecimal vatAmount = null;
		Matcher vm = RECEIPT_VAT.matcher(text);
		if (vm.find()) {
			vatRate = parseGermanDecimal(vm.group(1));
			vatAmount = parseGermanDecimal(vm.group(2));
			if (vatAmount != null) {
				vatAmount = vatAmount.setScale(2, RoundingMode.HALF_UP);
			}
		}
		String lower = text.toLowerCase(Locale.ROOT);
		String domain = "ACCOUNTING";
		if (lower.contains("liter") && (lower.contains("super") || lower.contains("diesel") || lower.contains("e10") || lower.contains("tankstelle"))) {
			domain = "REFUELING";
		} else if (lower.contains("werkstatt") || lower.contains("tüv") || lower.contains("kfz") || lower.contains("reifenwechsel")) {
			domain = "CAR_EXPENSE";
		}
		return new ExtractedReceipt(merchant, date, "EUR", total, vatAmount, vatRate, List.of(), domain, text, "REGEX_FALLBACK");
	}

	private static @Nullable String matchesAnyMedication(String analyteName, List<String> activeMedications) {
		String lower = analyteName.toLowerCase(Locale.ROOT);
		for (String med : activeMedications) {
			if (med != null && med.length() >= 4 && lower.contains(med.toLowerCase(Locale.ROOT))) {
				return med;
			}
		}
		return null;
	}

	private static String inferLabCategory(String analyteName) {
		String l = analyteName.toLowerCase(Locale.ROOT);
		if (l.contains("vitamin") || l.contains("ferritin") || l.contains("eisen") || l.contains("magnesium") || l.contains("zink") || l.contains("b12") || l.contains("folsäure")) {
			return "VITAMINS_MINERALS";
		}
		if (l.contains("tsh") || l.contains("ft3") || l.contains("ft4") || l.contains("cortisol") || l.contains("testosteron")) {
			return "HORMONES_THYROID";
		}
		if (l.contains("hba1c") || l.contains("glukose") || l.contains("glucose") || l.contains("cholesterin") || l.contains("ldl") || l.contains("hdl") || l.contains("triglycerid")) {
			return "METABOLIC_LIPIDS";
		}
		if (l.contains("got") || l.contains("gpt") || l.contains("ast") || l.contains("alt") || l.contains("ggt") || l.contains("kreatinin") || l.contains("gfr") || l.contains("bilirubin")) {
			return "LIVER_KIDNEY";
		}
		if (l.contains("crp") || l.contains("bsg") || l.contains("procalcitonin")) {
			return "INFLAMMATION";
		}
		return "BLOOD_PANEL";
	}

	private JsonNode parseJsonObject(String raw) {
		String trimmed = raw.trim();
		int start = trimmed.indexOf('{');
		int end = trimmed.lastIndexOf('}');
		if (start >= 0 && end > start) {
			trimmed = trimmed.substring(start, end + 1);
		}
		return objectMapper.readTree(trimmed);
	}

	private static @Nullable String textOrNull(JsonNode node, String field) {
		JsonNode child = node.get(field);
		if (child == null || child.isNull()) {
			return null;
		}
		String s = child.asText().trim();
		return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
	}

	private static @Nullable BigDecimal decimalOrNull(JsonNode node, String field) {
		JsonNode child = node.get(field);
		if (child == null || child.isNull()) {
			return null;
		}
		if (child.isNumber()) {
			return child.decimalValue();
		}
		return parseGermanDecimal(child.asText());
	}

	public static @Nullable BigDecimal parseGermanDecimal(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String cleaned = raw.trim().replace(" ", "");
		if (cleaned.contains(",") && cleaned.contains(".")) {
			// e.g. 1.234,56 -> 1234.56
			if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
				cleaned = cleaned.replace(".", "").replace(",", ".");
			} else {
				cleaned = cleaned.replace(",", "");
			}
		} else if (cleaned.contains(",")) {
			cleaned = cleaned.replace(",", ".");
		}
		try {
			return new BigDecimal(cleaned);
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static @Nullable LocalDate parseLocalDate(@Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		String s = raw.trim();
		try {
			return LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE);
		} catch (DateTimeParseException ignored) {
			return findFirstDate(s);
		}
	}

	private static @Nullable LocalDate findFirstDate(String text) {
		Matcher iso = ISO_DATE.matcher(text);
		if (iso.find()) {
			try {
				return LocalDate.of(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
			} catch (Exception ignored) {
				// try German date next
			}
		}
		Matcher de = GERMAN_DATE.matcher(text);
		if (de.find()) {
			try {
				return LocalDate.of(Integer.parseInt(de.group(3)), Integer.parseInt(de.group(2)), Integer.parseInt(de.group(1)));
			} catch (Exception ignored) {
				return null;
			}
		}
		return null;
	}

	private static @Nullable String firstMeaningfulLine(String text) {
		for (String line : text.split("\\R", -1)) {
			String t = line.trim();
			if (t.length() >= 3) {
				return t;
			}
		}
		return null;
	}

	private static <E extends Enum<E>> @Nullable E parseEnum(Class<E> enumType, @Nullable String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return Enum.valueOf(enumType, raw.trim().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static int countNonWhitespace(String s) {
		int count = 0;
		for (int i = 0; i < s.length(); i++) {
			if (!Character.isWhitespace(s.charAt(i))) {
				count++;
			}
		}
		return count;
	}

	private static String truncate(String s, int maxLen) {
		return s.length() <= maxLen ? s : s.substring(0, maxLen);
	}

	private static void deleteQuietly(@Nullable Path path) {
		if (path != null) {
			try {
				Files.deleteIfExists(path);
			} catch (IOException ignored) {
				// Best-effort temp cleanup
			}
		}
	}
}
