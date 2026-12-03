# DNS Switch

An Android app that puts a single Quick Settings tile between Cloudflare's 1.1.1.1 (encrypted, over DNS-over-HTTPS) and your network's default DNS.

[Get it on Google Play](https://play.google.com/store/apps/details?id=com.bdenney.dnsswitch)

## How it works

Android doesn't let regular apps change the system DNS, so DNS Switch uses `VpnService` to set up a DNS-only local VPN:

- The VPN advertises a fake DNS server (`10.111.222.2`) and routes only that address through the tunnel. All other traffic stays on the normal network.
- Each DNS query that arrives on the tunnel is sent to `https://1.1.1.1/dns-query` (falling back to `1.0.0.1`) as an RFC 8484 POST, and the answer is written back as if the fake server had replied.
- The app excludes itself from the VPN so its own DoH requests don't loop.

Nothing is logged or stored. See the [privacy policy](https://bdenney.github.io/dnsswitch-privacy-policy/).

### Limitations

- A specific Private DNS hostname in system settings overrides the app. Leave Private DNS on Automatic or Off.
- Android allows one VPN at a time.
- Only IPv4 UDP DNS is handled.

## Building

Requires JDK 17 and the Android SDK.

```sh
./gradlew assembleDebug
```

Release builds are signed with a key supplied through Gradle properties (for example in `~/.gradle/gradle.properties`); none are included in this repository:

```properties
CRYPTOGRAM_STORE_FILE=/path/to/keystore.jks
CRYPTOGRAM_STORE_PASSWORD=...
CRYPTOGRAM_KEY_ALIAS=...
CRYPTOGRAM_KEY_PASSWORD=...
PLAY_PUBLISHER_KEY=/path/to/play-service-account.json   # only for ./gradlew publishBundle
```

## Disclaimer

DNS Switch is an independent app and isn't affiliated with or endorsed by Cloudflare, Inc.

## License

[MIT](LICENSE)
