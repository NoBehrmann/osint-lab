# OSINT Lab

A local OSINT toolkit with a web interface. Enter a domain, IP, URL, email address, username,
phone number or company name, or upload a file. The app detects the target type, lists the tools
that apply, runs the ones you pick and puts the results into one report.

By default it runs on `http://127.0.0.1:8080`, only reachable from your own machine. It can also
run in Docker on a server, behind a login and HTTPS (see [Docker](#docker)).

For a short how-to, see [guide.txt](guide.txt).

## Requirements

- Java 21 (JDK) and Maven
- Python 3.12 or 3.13, available as `python`
- Git, used to install theHarvester (it isn't on PyPI)
- Windows for the helper scripts (`run.cmd`, `setup-python-tools.cmd`). The Java and Python code
  itself is cross-platform.

`run.cmd` uses a portable JDK and Maven from a `.tools` folder next to the repo if it finds one
(`..\.tools\jdk-21*`, `..\.tools\apache-maven-*`), and the ones on your `PATH` otherwise.

Optional:

- **PhoneInfoga**: download the binary from the
  [releases page](https://github.com/sundowndev/phoneinfoga/releases) and put it at
  `..\.tools\phoneinfoga\phoneinfoga.exe`.
- **ExifTool**: needed for video, PDF and Office metadata (photos work without it). Download the
  Windows 64-bit zip from [exiftool.org](https://exiftool.org), extract it to `..\.tools\exiftool\`
  and rename `exiftool(-k).exe` to `exiftool.exe`. Keep the `exiftool_files` folder next to it.
- **GeoCLIP** (Photo Geolocation): installed by `setup-python-tools.cmd`. It pulls in PyTorch and
  downloads 1-2 GB of model weights. To skip it, remove `geoclip` from
  [python-tools.txt](python-tools.txt).

All paths can be changed in [application.properties](src/main/resources/application.properties).

## Setup

```
git clone https://github.com/<you>/osint-lab.git
cd osint-lab
setup-python-tools.cmd
run.cmd
```

`setup-python-tools.cmd` creates a Python virtual environment in `..\.tools\venv` and installs the
tools from `python-tools.txt` and `python-tools-git.txt`, in the tested versions listed there. Run
it once, and again after those files change.

`run.cmd` builds the app and starts it. Open `http://127.0.0.1:8080` and stop it with `Ctrl+C`.

The Java tools work right away. The Python tools need `setup-python-tools.cmd` to have run, and
PhoneInfoga needs its binary.

Folders created next to the repo (not part of it):

```
.tools\   portable JDK and Maven (optional), PhoneInfoga, ExifTool, Python venv, model cache
.m2\      Maven repository (set in .mvn/maven.config, delete that file to use your default one)
.tmp\     temp files, caches and uploads
```

## Docker

The image contains everything: Java, the Python tools, ExifTool, PhoneInfoga and the GeoCLIP model.
You only need Docker.

```
docker compose up -d
```

Open `http://127.0.0.1:8080`. Like the normal setup, it is only reachable from your own machine, so
no login is needed. Optional settings (GitHub token, Instagram session, a password) go in a `.env`
file; copy [.env.example](.env.example) to `.env` to start.

The first build takes a while and the image is about 4 GB, most of it PyTorch and the GeoCLIP
model. Without Photo Geolocation it is much smaller:

```
docker compose build --build-arg GEOCLIP=false
```

**On a server with HTTPS:** point a domain's DNS at the server, set `OSINTLAB_DOMAIN` and
`OSINTLAB_AUTH_PASSWORD` in `.env` and start it with the `https` profile.
[Caddy](https://caddyserver.com) then gets a Let's Encrypt certificate and serves the app on
`https://<your domain>`; ports 80 and 443 must be open. Caddy refuses to start without a password,
so the app can't end up on the internet without a login.

```
docker compose --profile https up -d
```

The app port itself stays bound to `127.0.0.1`, so the only way in from outside is through Caddy.
Settings from `.env` are passed to the container as environment variables (see
[.env.example](.env.example)). Uploads and temporary files live inside the container and are
cleared on restart; nothing needs a volume.

**Prebuilt image:** the GitHub Actions workflow in `.github/workflows/docker.yml` builds the image
on every push to `main` and publishes it as `ghcr.io/<owner>/osint-lab`. To use it instead of
building, set `OSINTLAB_IMAGE=ghcr.io/<owner>/osint-lab:latest` in `.env` and run
`docker compose pull` before `docker compose up -d`. New packages on GHCR are private; make the
package public in its settings on GitHub, or run `docker login ghcr.io` on the server first.

The image is built for `linux/amd64`. The Dockerfile also supports `linux/arm64`
(`docker build --platform linux/arm64 .`).

## Access and login

There is no login by default. The app listens on `127.0.0.1`, so nobody else can reach it.

To turn on a login, set a password: `osintlab.auth.password` in `secrets.properties`, or
`OSINTLAB_AUTH_PASSWORD` in `.env` for Docker. The browser then asks for a username and password on
the first visit. The username is `osint` unless you change `osintlab.auth.username`
(`OSINTLAB_AUTH_USERNAME`).

If `server.address` is changed to anything other than a local address, for example `0.0.0.0` to
open the app to your network, it refuses to start without a password. `osintlab.auth.required=false`
turns that check off. The Docker setup uses it because Docker publishes the port on `127.0.0.1`
only.

Use HTTPS (the `https` profile above) when the login goes over a network you don't control, since
the browser sends the password with every request.

POST and DELETE requests from other websites are always blocked, so a page you visit can't start
lookups in the background.

## Tools

| Tool | Input | Source | What you get |
|------|-------|--------|--------------|
| DNS Records | domain, URL | Java | A, AAAA, MX, NS, TXT, SOA and reverse DNS |
| WHOIS / RDAP | domain, IP, URL | Java | registration data, with classic WHOIS for ccTLDs like `.de` and `.eu` |
| Subdomains (CT) | domain | crt.sh, CertSpotter | subdomains from Certificate Transparency logs, resolved to IPs |
| theHarvester | domain | Python | emails, hosts and IPs from public sources |
| Lookalike Domains | domain | dnstwist | registered typo and phishing domains |
| TLS Certificate | domain, URL, IP | Java | chain, validity, SANs, fingerprints, trust check |
| HTTP Inspector | domain, URL | Java | headers, redirects, security headers, technologies, emails on the page, robots.txt, security.txt |
| Wayback Machine | domain, URL | archive.org | snapshot timeline and archived URLs |
| IP Intelligence | IP, domain | ip-api.com | location, ISP, ASN, reputation links |
| Exposed Services | IP, domain | Shodan InternetDB | open ports, software and known CVEs from Shodan's own scans |
| Network & Blacklists | IP, domain | RIPEstat, DNS | ASN owner, abuse contact, RPKI status, spam blacklists |
| Holehe | email | Python | which of about 120 sites an email is registered on |
| Sherlock | username, email | Python | username on 400+ sites |
| Maigret | username, email | Python | username on the top 500 of about 3000 sites, with profile details |
| Profile Details | username | public APIs | join dates, bios and linked accounts on Bluesky, Keybase, Reddit (Arctic Shift), Hacker News, Mastodon, Lichess, Chess.com, Steam, Telegram |
| Code Platforms | username, email | GitHub, GitLab, Codeberg | profile, orgs, SSH/GPG keys, commit emails; finds the GitHub account for an email |
| Data Breaches | email, username | XposedOrNot, LeakCheck | breach names and exposed data types (no passwords) |
| Social Media Links | username, email, phone | links | direct links to check Facebook, Instagram, X, TikTok, LinkedIn and others by hand |
| Instagram Profile | username | Instagram session | profile, recent posts, hashtags, locations |
| Toutatis | username | Python, Instagram session | Instagram ID, masked recovery email and phone |
| Email Analysis | email | Java | MX, SPF, DMARC, provider, disposable check, Gravatar |
| Phone Lookup | phone | libphonenumber | validity, country, region, line type, carrier |
| PhoneInfoga | phone | PhoneInfoga | search queries for social media, reputation and people-search sites |
| Company Registries | company name, LEI, EU VAT number | GLEIF, SEC EDGAR, VIES | legal entity, registry number, ownership, US filings, VAT check |
| Employees | company | CrossLinked | LinkedIn employees found through search engines |
| File Metadata | file | ExifTool | GPS with map link, device, dates, author, software, video GPS tracks, file hashes |
| Photo Geolocation | image | GeoCLIP | estimated location from the image content, runs locally |
| Dork Generator | domain, username, email, phone, company | links | ready-made search engine queries |
| Reverse Image | URL, image | links | Google Lens, Bing, Yandex and TinEye |

[tools.txt](tools.txt) lists more tools that could be added.

## Configuration

Copy `secrets.properties.example` to `secrets.properties` (it is in `.gitignore`) for these
optional settings. In Docker, set them in `.env` instead.

- `osintlab.github.token`: Code Platforms works without a token, but GitHub then allows only 60
  requests per hour, which is about 7 lookups. A fine-grained token with no permissions raises that
  to 5000.
- `osintlab.instagram.sessionid`: needed by Instagram Profile and Toutatis. Instead of setting it
  here you can click "Load from browser" in the app, which reads the `sessionid` cookie from your
  own browser (Firefox works best; current Chrome and Edge often block it). This button isn't
  available in Docker, where there is no browser to read from. The token stays in server memory
  and is never sent to the page. Use a secondary account, because Instagram may flag
  accounts used for lookups.

In `application.properties`, `osintlab.sec.contact` is the contact address sent to SEC EDGAR, which
requires one. Set it to your own address if you use Company Registries a lot.

## Files

The File button accepts any file up to 1 GB. The file is uploaded once, stored in `..\.tmp\uploads`
and shared by all tools you tick. Uploads are deleted after 30 minutes, when you choose another
file, or when the app restarts.

File Metadata reads:

- photos: GPS, camera, lens, serial numbers, software, dates
- videos: GPS, recording device, creation time (UTC), and GPS tracks from dashcams, drones and
  action cameras
- PDF and Office files: author, last editor, company, software, editing time, revision

For finding where a photo was taken there are three options. File Metadata gives exact GPS
coordinates if the photo still has them (social media usually removes them). Photo Geolocation
estimates the location from what the picture shows, usually down to the region or country. Reverse
Image links to the search engines; for an uploaded file you drop the image into the engine
yourself, since none of them offers a free API.

## How it works

The backend is Spring Boot (Java 21), and the frontend is plain HTML, CSS and JavaScript in
`src/main/resources/static`.

- Every tool is a Spring bean that implements `OsintTool` (or `FileTool` for uploads) and returns
  a map that is sent to the browser as JSON. [ToolRegistry](src/main/java/com/osintlab/tools/ToolRegistry.java)
  holds the catalog shown in the UI.
- Input is validated in [Inputs](src/main/java/com/osintlab/support/Inputs.java) before it is used.
  External programs are started without a shell, and arguments come after `--`, so input can't be
  read as an option.
- [ToolExecutor](src/main/java/com/osintlab/tools/ToolExecutor.java) limits how many tools run at
  once and caches results. "refresh" in the UI skips the cache.
- [AccessFilter](src/main/java/com/osintlab/web/AccessFilter.java) handles the login and blocks
  cross-site requests.
- Settings for the Docker image are in `application-docker.properties`, a Spring profile that the
  image switches on with `SPRING_PROFILES_ACTIVE=docker`.

To add a tool, create a `@Component` class that implements `OsintTool` and add an entry with the
same id to `ToolRegistry`.

## Tests and updates

`mvn test` runs the tests. They need no network and no Python tools: input validation, the login
and cross-site filter, the upload store, the result cache, metadata reading from a test photo, and
a check that every tool in the catalog exists and starts.

On GitHub, every push and pull request runs the tests, builds the Docker image and then starts it
for a smoke test ([.github/smoke-test.sh](.github/smoke-test.sh)). The smoke test checks that the
tools inside the image work: phone lookup, PhoneInfoga, ExifTool on an uploaded photo and Photo
Geolocation. It only runs tools that work offline, so no searches go to third parties. The image is
published only if everything passes.

Versions are pinned: the Python tools in `python-tools.txt`, Java libraries in `pom.xml`, and base
images in the `Dockerfile`. Dependabot opens a pull request every week when something has a new
version, and the checks above run on it before you merge. Three things are updated by hand:
theHarvester (`python-tools-git.txt`, not on PyPI), the PyTorch version (`TORCH_VERSION` in the
Dockerfile) and PhoneInfoga (`PHONEINFOGA_VERSION` and its checksums in the Dockerfile).

## Limitations and legal

- Passive OSINT only: no port scanning, mailbox probing or brute forcing.
- Some tools depend on scraping or undocumented endpoints and will break when those sites change.
  Search engines sometimes block automated queries; the affected tool reports it.
- Scraping Instagram and LinkedIn is against their terms of service, and collecting personal data
  falls under the GDPR. Use this only for your own research, CTFs or authorised engagements.
