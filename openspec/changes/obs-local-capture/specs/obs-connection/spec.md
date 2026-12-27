# Delta Spec: obs-connection

New capability. Find, authenticate and keep a connection to OBS Studio (obs-websocket v5) on the local network.

## ADDED Requirements

### Requirement: Discovery
On entry, the system SHALL try the last successful host and port first. If that fails or none exists, it SHALL scan the device's IPv4 /24 on port 4455. A host MUST count as found only if it sends an obs-websocket `Hello`. Multiple found hosts MUST be selectable by the user.

#### Scenario: Last host reachable
- GIVEN a stored host that sends `Hello`
- WHEN the connect screen opens
- THEN it connects without a scan

#### Scenario: Unrelated service
- GIVEN a subnet host with port 4455 open that sends no `Hello`
- WHEN the scan runs
- THEN that host is not listed

#### Scenario: Nothing found
- GIVEN no host sends `Hello`
- WHEN the scan ends
- THEN an "OBS not found" message with a firewall/network hint is shown

### Requirement: Manual entry
Manual host and port entry SHALL always be available, including during a scan, with port defaulting to 4455. An empty or malformed host, or a port outside 1..65535, MUST be rejected without attempting a connection.

#### Scenario: Invalid port
- GIVEN port "70000"
- WHEN the user connects
- THEN a validation error is shown and no socket is opened

### Requirement: Handshake and authentication
The system SHALL complete `Hello`/`Identify`, using challenge authentication when `Hello` requests it, and MUST subscribe to scene events only. The connection is established only on `Identified`; only then SHALL host and port be remembered.

#### Scenario: No authentication
- GIVEN `Hello` without a challenge
- WHEN identifying
- THEN it connects without a password

#### Scenario: Wrong or missing password
- GIVEN authentication is required
- WHEN the password is wrong or absent
- THEN a password error is shown and no automatic retry occurs

### Requirement: Password protection
The password is optional. If stored, it MUST be encrypted on the device and MUST NOT appear in logs, error messages or settings string output. If it cannot be decrypted, the system SHALL ask for it again without crashing.

#### Scenario: Stored password reused
- GIVEN a previously successful password
- WHEN the app reconnects after restart
- THEN authentication succeeds without typing

#### Scenario: Key lost
- GIVEN the stored value cannot be decrypted
- WHEN it is read
- THEN the user is prompted for the password

### Requirement: Connection states and reconnect
The UI SHALL distinguish searching, connecting, connected, reconnecting and failed states. After an unexpected loss of an established connection, the system SHALL reconnect with increasing, bounded delays until success, user exit, or authentication failure. While reconnecting, the translator screen and subtitle history SHALL stay visible, with a reconnecting notice over the picture. If OBS ends the session with close code 4011 (SessionInvalidated, the user kicked this client), the system MUST NOT reconnect automatically and SHALL tell the user.

#### Scenario: OBS restarted
- GIVEN a connected session
- WHEN OBS closes and later reopens
- THEN a "connection lost" state is shown and capture resumes

#### Scenario: Kicked by OBS
- GIVEN a connected session
- WHEN OBS closes it with code 4011
- THEN no automatic reconnect happens and a disconnected-by-OBS message is shown

#### Scenario: User leaves
- GIVEN reconnection is in progress
- WHEN the user leaves the OBS source
- THEN attempts stop and the socket is closed

### Requirement: Localization
All OBS strings SHALL exist in `values` and `values-tr`.

#### Scenario: Both locales
- GIVEN a new OBS string key
- WHEN resources are checked
- THEN it exists in both files
