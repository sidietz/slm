# Fix Plan: Nextcloud CalDAV Calendar Auto-Discovery (`.../remote.php/dav`)

## Root Cause Diagnosed

From [`application.properties`](file:///home/simon/code/eclipse/slm/src/main/resources/application.properties#L55) and `slm.log`:
- `slm.caldav.base-url` is set to Nextcloud's standard primary CalDAV address:
  `http://192.168.168.61/nextcloud/remote.php/dav`
- [`CalDavProperties.resolveCalendarHomeUrl()`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/config/CalDavProperties.java#L69-L80) only appended `/remote.php/dav/calendars/<username>/` when the URL path was empty or `/`.
- Because `/nextcloud/remote.php/dav` is non-empty, [`CalDavClient.discoverCalendars()`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java#L63-L86) sent `PROPFIND Depth: 1` directly to the DAV **root** (`/nextcloud/remote.php/dav/`), whose direct children are top-level collections (`files/`, `calendars/`, `principals/`, `addressbooks/`) rather than `<c:calendar/>` collections — resulting in HTTP `207` with `0 discovered` calendars.

---

## Fix Plan

### 1. Standard RFC 4791 CalDAV Discovery in [`CalDavClient.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/service/CalDavClient.java)
Implement automatic discovery of the user's `calendar-home-set` before running `PROPFIND Depth: 1`:
1. If the configured `baseUrl` does **not** already point to a `/calendars/...` collection:
   - Send `PROPFIND Depth: 0` on `baseUrl` requesting `<d:current-user-principal/>` and `<c:calendar-home-set/>`.
   - If `<c:calendar-home-set><d:href>...</d:href></c:calendar-home-set>` is returned directly, resolve and use it.
   - Otherwise, if `<d:current-user-principal><d:href>...</d:href></d:current-user-principal>` is returned (e.g. `/nextcloud/remote.php/dav/principals/users/simon/`), send `PROPFIND Depth: 0` on that principal URL requesting `<c:calendar-home-set/>` → resolves to `/nextcloud/remote.php/dav/calendars/simon/` (this also works even if a Nextcloud user's internal UID differs from their login username or email!).
   - If neither property is returned, fall back to the normalized URL from `CalDavProperties.resolveCalendarHomeUrl()`.
2. Run `PROPFIND Depth: 1` on the resolved `calendar-home-set` URL to list all `<c:calendar/>` collections.
3. Also normalize `resolveUrl(String href)` against the server origin (`scheme://host[:port]`) cleanly for root-relative `/nextcloud/remote.php/dav/...` hrefs returned by Nextcloud under a subpath.

### 2. Smarter URL Fallback in [`CalDavProperties.java`](file:///home/simon/code/eclipse/slm/src/main/java/de/oberamsystems/slm/config/CalDavProperties.java)
Update `resolveCalendarHomeUrl()` so that every common Nextcloud URL format works even without principal discovery:
- `http://host/nextcloud/remote.php/dav` (or `/remote.php/dav/`) → appends `calendars/<username>/`
- `http://host/nextcloud` (no `/remote.php/dav` segment) → appends `/remote.php/dav/calendars/<username>/`
- `http://host/nextcloud/remote.php/dav/calendars/<username>/` → kept as-is (ensuring trailing `/`)

### 3. Tests
- Extend [`CalDavIntegrationIT.java`](file:///home/simon/code/eclipse/slm/src/test/java/de/oberamsystems/slm/CalDavIntegrationIT.java) with a test configuring `baseUrl = http://127.0.0.1:<port>/nextcloud/remote.php/dav` (subpath + DAV root, exact match to your setup!) and verifying:
  - `PROPFIND Depth: 0` on `/nextcloud/remote.php/dav` → `current-user-principal` → `calendar-home-set` → `PROPFIND Depth: 1` discovers calendars, events, and tasks cleanly.
- Add unit tests for `CalDavProperties.resolveCalendarHomeUrl()` covering root URL, subpath root, `/remote.php/dav`, and full `/calendars/<user>/` URLs.
