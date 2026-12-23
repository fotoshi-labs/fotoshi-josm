# Desktop API usage

The plugin reads coverage and gallery data through the Fotoshi JOSM integration
at `https://osm.fotoshi.com/api/fotoshi/josm`. No client API key is shipped.

Explore uses the shared z14 editor vector tiles; Review uses a paginated area
query. Galleries use cursor pagination and load on selection. Public renditions
are limited to 1280 pixels by default, with an explicit signed 2048-pixel detail
request. Requests have timeouts and response-size limits.

If a selected OSM object contains `fotoshi`, `fotoshi:photo` or `image:fotoshi`
references and no matching place is loaded, the viewer resolves the selected
photo via `GET https://api.fotoshi.com/v1/places?oid=<photo_id>&limit=1` and
opens the exact photo through the editor gallery. Only the matching FID is
retained; gallery eligibility and attribution still come from the editor API.
The bounded session cache includes missing IDs and is populated from loaded
galleries. An explicit Reload can recheck an unavailable reference. No lookup
is made when panning or zooming.

OCR requires an explicit user request and a selected photo crop. It is a remote
service operation, unlike local opening-hours formatting. Errors do not
automatically repeat OCR requests. Photos may disappear following moderation.

Optional Overture attributes and Fotoshi suggestions depend on API support.
The plugin checks supported mapping versions, current photo evidence and
conflicting values before offering tag actions. Missing data is not inferred
from the place's existing name or OSM tags. Server quotas can limit requests.

## OSM source attributes

OSM names, source tags, preset labels and marker icons come from the linked
object in the current JOSM dataset, including local edits. The plugin ignores
API copies of OSM tags. If the linked object is not loaded, load it into JOSM;
cached API attributes are not substituted for current OSM data.

Fotoshi photo-backed suggestions and Overture attributes remain independent
reviewable proposals. They do not become source OSM tags until explicitly
accepted in JOSM. Unmapped Fotoshi/Overture places retain their provider data
for the Add to map review.
