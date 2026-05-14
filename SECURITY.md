# Security

## Reporting a vulnerability

Open a private advisory on the GitHub repository. Do not file a public issue for security bugs.

## Known security considerations

These are intentional trade-offs in the current design. Operators should understand them before deploying.

### CORS open to any origin

The embedded HTTP server uses `anyHost()`, accepting cross-origin requests from every origin. Any web page the user visits can send requests to the device API. This is intentional for ease of integration during early development but should be addressed before production by restricting origins or adding authentication.

### Server bound to all network interfaces

The server listens on `0.0.0.0`, making it reachable on every network interface the device is connected to. In environments where the device is on a shared or untrusted network, this exposes the API to other hosts. Restrict the bind address or place the device behind a firewall if this is a concern.

### ADB and cloud backups enabled

`android:allowBackup="true"` is set in the manifest. This allows ADB and cloud backup tools to extract the app's private database, which contains asset URIs and device configuration. Set to `false` if you do not need backup support.

### Exception messages included in error responses

Internal exception messages are currently forwarded to HTTP error responses. These can leak implementation details such as file paths, class names, or database schema information. This will be removed in a future release; in the meantime, do not expose the device API on public networks.

### Cleartext HTTP traffic permitted

`network_security_config.xml` sets `cleartextTrafficPermitted="true"` globally, allowing the WebView to load `http://` URLs. This is intentional to support HTTP sources (e.g. internal servers without TLS). It means all cleartext network traffic from the app is permitted — not just WebView requests.
