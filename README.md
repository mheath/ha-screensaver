# HA Screensaver

A screensaver for wall-mounted Fully Kiosk tablets: a Spring Boot app that connects to Home Assistant and rotates scenes in the browser. This version has the clock, the NetWare-style snakes, today's (or tomorrow's) calendar, a list of low batteries, and a list of pending updates. Design: `docs/superpowers/specs/2026-10-08-ha-screensaver-design.md`, `docs/superpowers/specs/2026-10-09-calendar-scene-design.md`, `docs/superpowers/specs/2026-11-10-low-batteries-scene-design.md`, and `docs/superpowers/specs/2026-12-09-updates-scene-design.md`.

## Build

```bash
./mvnw package                # backend + frontend + all tests
./mvnw spring-boot:build-image -Dspring-boot.build-image.imageName=ha-screensaver:latest
```

Backend-only iteration: `./mvnw test -Dskip.npm -Dskip.installnodenpm`.

## Run

With Docker Compose: copy `config/compose.example.yaml` to `compose.yaml` on the server, put your settings in `application.yaml` next to it and `HA_TOKEN=<token>` in `.env`, then `docker compose up -d`. It runs the published image, `ghcr.io/mheath/ha-screensaver:latest`.

Or with plain Docker:

```bash
docker run -d --name ha-screensaver -p 8080:8080 \
  -e HA_TOKEN=<long-lived access token> \
  -e SPRING_CONFIG_ADDITIONAL_LOCATION=/config/ \
  -v /srv/ha-screensaver/config:/config:ro \
  ha-screensaver:latest
```

`/srv/ha-screensaver/config/application.yaml` holds the `screensaver.*` settings — start from `config/application.example.yaml`. Create the token in Home Assistant under your profile → Security → Long-lived access tokens.

The low-batteries scene lists devices whose battery is below `screensaver.batteries.threshold` (percent, default `10`) or has been unavailable for `screensaver.batteries.dead-after` (default `1h`). Entity ids under `screensaver.batteries.exclude` are never shown. The scene only appears while something qualifies; `config/application.example.yaml` has the details.

The updates scene lists every `update.*` entity that Home Assistant reports as having an update waiting, with the installed and latest versions. Entities under `screensaver.updates.pinned` (your router and network gear, say) are shown first, in the order listed, and highlighted. Entities under `screensaver.updates.exclude` are never shown, and skipping an update in Home Assistant hides it too. The scene only appears while some update is pending.

Config is read at startup. After editing it, restart the container; every kiosk reloads itself once it reconnects. An invalid config stops startup with the validation errors in the container log.

Health and build info: `/actuator/health`, `/actuator/info`.

## Fully Kiosk

Set each tablet's screensaver URL to `https://<host>/?kiosk=<id>`, where `<id>` matches a key under `screensaver.kiosks` (any other id gets the defaults). The screensaver timeout and schedule stay in Fully's settings.

## HAProxy

The kiosks hold a Server-Sent Events connection open. The app sends a heartbeat every 15 s, so any `timeout server` / `timeout client` of 30 s or more is fine. Don't enable compression for `text/event-stream` — it buffers the stream.

To refuse connections that don't come through HAProxy, list its address under `screensaver.access.allowed-addresses` (IP addresses or CIDR ranges). Anyone else gets a `403` explaining why, the connection is closed, and the refusal is logged. The check uses the TCP peer address, so an `X-Forwarded-For` header can't get around it. Anything that calls the app directly — such as a health monitor polling `/actuator/health` — needs to be on the list too. If the app sees every connection coming from a Docker bridge address (such as `172.17.0.1`), Docker's userland proxy is rewriting the source; check the address in the log line.

## Working on scenes

```bash
cd src/main/frontend
npx vite
```

- `http://localhost:5173/?demo` — canned data, no backend needed.
- `?scene=snakes`, `?scene=clock`, `?scene=calendar`, `?scene=low-batteries`, or `?scene=updates` — show only that scene.
- Without `?demo`, the dev server proxies `/api` to a Boot app on `localhost:8080`.

The small orange dot in the bottom-right corner means the kiosk has lost the stream or the backend has lost Home Assistant.

## License

Public domain. To the extent possible under law, the authors have waived all copyright and related or neighboring rights to this work under [CC0 1.0 Universal](https://creativecommons.org/publicdomain/zero/1.0/); see [`LICENSE`](LICENSE). Dependencies, such as Spring and the VT323 font, keep their own licenses.
