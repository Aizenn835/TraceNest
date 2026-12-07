# TraceNest

> A self-hosted network intelligence and security monitoring platform for observing devices on an authorized local network.

TraceNest is a security camera and logbook for a home or lab network. It aims to answer:

**What is on my network, is it behaving normally, and how do I know when it is not?**

The project will discover reachable devices, maintain an inventory, track changes, and eventually raise understandable rule-based alerts through a dashboard.

> [!NOTE]
> **Project status:** Planning phase — implementation has not started yet.
>
> TraceNest is an educational and portfolio project. It is not an enterprise SIEM or intrusion detection system, and it will not claim to be one.

---

## Table of Contents

- [Project Goals](#project-goals)
- [Guiding Principles](#guiding-principles)
- [Scope](#scope)
- [Constraints](#constraints)
- [Actors](#actors)
- [Requirements](#requirements)
- [Architecture](#architecture)
- [Network Discovery Methodology](#network-discovery-methodology)
- [Deployment Model](#deployment-model)
- [API Contract](#api-contract)
- [Database Schema](#database-schema)
- [Python Collector Design](#python-collector-design)
- [Preliminary Domain Model](#preliminary-domain-model)
- [Future Security Detection](#future-security-detection)
- [Remaining Planning Steps](#remaining-planning-steps)
- [Risks and Limitations](#risks-and-limitations)
- [Technology Stack](#technology-stack)

---

## Project Goals

TraceNest is intended to:

1. Find reachable devices on an authorized local network.
2. Maintain a device inventory with first-seen and last-seen timestamps.
3. Notice changes, such as a new device appearing or a known device going missing.
4. Raise alerts based on simple, understandable rules.
5. Display collected information through a dashboard.

### Why This Project?

- Goes beyond CRUD: data flows from a collector, through a rules-driven backend, into a database and dashboard.
- Builds practical skills in networking, Linux, Python, Spring Boot, PostgreSQL, and security thinking.
- Supports backend development goals because the backend handles the application's core logic.

## Guiding Principles

- Understand networking concepts before implementing discovery.
- Design the architecture before writing code.
- Build incrementally and test each module before integration.
- Document technical decisions and problems encountered.
- Avoid unnecessary technology and overengineering.
- Deliver a working, demonstrable MVP before adding advanced features.

---

## Scope

### MVP

- Identify the local network.
- Discover reachable devices.
- Collect IP and MAC addresses when obtainable.
- Maintain a basic device inventory.
- Send scan results to a backend API.
- Persist device information in PostgreSQL.
- Display discovered devices in a simple interface, including a basic online/offline badge.

### Planned After the MVP

- Event history timeline and reappeared-device tracking.
- Security rules and alerts.
- System resource monitoring (CPU, memory, disk, and uptime).
- Notifications and secure remote access.
- Passive network listening and ping-based confirmation.

---

## Constraints

- Initially run on an Ubuntu development machine.
- Monitor only networks owned by the operator or explicitly authorized for monitoring.
- Do not assume router administration access.
- Account for firewalls, Wi-Fi client isolation, and devices that ignore ping.
- Avoid collecting unnecessary personal or sensitive information.
- Do not present TraceNest as a complete enterprise security product.

## Actors

| Actor | Role |
|---|---|
| Owner/operator | Runs the system, views the dashboard, and tunes rules. |
| Collector | A machine actor that authenticates to the backend and pushes data. |
| Monitored network and hosts | The things being observed; they are not users of the system. |

The MVP requires only a single owner role. Multi-user roles may be considered later.

---

## Requirements

### Functional Requirements (MVP)

| ID | Requirement |
|---|---|
| FR1 | The collector identifies its local interface, IP address, and subnet. |
| FR2 | The collector discovers reachable devices and records IP and MAC addresses when obtainable. |
| FR3 | The collector sends results to the backend over an authenticated API. |
| FR4 | The backend validates and stores devices. Seeing a known device again updates its record instead of creating a duplicate. |
| FR5 | The backend tracks first-seen and last-seen timestamps for each device. |
| FR6 | The dashboard lists devices with a basic online/offline badge. |

### Non-Functional Requirements

| Area | Requirement |
|---|---|
| Correctness | Repeated scans must not create duplicate devices. |
| Safety | Scans run only against a configured authorized subnet. The collector refuses anything else. |
| Modularity | The collector and backend communicate only through the API contract. |
| Privacy | Store only necessary information: IP, MAC, timestamps, and optional hostname. |
| Honesty | Results are labeled as observed, never guaranteed complete. |
| Operability | Runs on Ubuntu using Docker Compose. |

---

## Architecture

### Components and Responsibilities

| Component | Responsibility | Must Not |
|---|---|---|
| Collector (Python) | Scan the network and shape raw results into structured data. | Store long-term data or decide alerts. |
| Backend (Spring Boot) | Validate data, deduplicate devices, apply business rules, handle alerts and authentication. | Perform network scanning. |
| PostgreSQL | Persist application data and history. | Hold business logic. |
| Dashboard (React) | Display collected information. | Talk directly to the database or collector. |

The collector is deliberately simple: it reports facts, while the backend decides what those facts mean. Adding another collector later should not require backend changes.

### Data Flow

1. The collector discovers devices on the local subnet.
2. It structures the results into one scan payload.
3. It sends the payload to the backend API.
4. The backend validates and processes the payload.
5. PostgreSQL stores devices, observations, events, and later alerts.
6. The React dashboard reads from the backend and displays the data.

### Why Python for the Collector?

- Mature libraries for packet work and system metrics.
- Fast to experiment with, which is useful for network trial and error.
- A natural fit for Linux.
- The collector is small, so Java's structure would add overhead without much benefit.

Java and Spring Boot are suited to the backend because it contains the application's logic, validation, rules, security, and database work.

### Privilege Note

Sending ARP packets on Linux usually requires elevated privileges. The collector should run with the minimum privileges it needs.

---

## Network Discovery Methodology

### Core Concepts

- **IP address:** A logical address that can change, for example through DHCP.
- **MAC address:** Identifies a network card and is generally more stable, although phones often use randomized MAC addresses per network.
- **ARP:** A machine asks who has a given IP address, and the device replies with its MAC address. ARP works within the same subnet. Devices that ignore ping may still answer ARP.
- **ICMP (ping):** Checks whether a device responds. Many devices and firewalls drop ICMP requests, so silence does not prove that a device is absent.

### How the Collector Finds Its Target

1. Read the collector's network interface.
2. Get the interface IP address and subnet mask (for example, a `/24` network).
3. Compare that subnet with the configured authorized subnet.
4. If they do not match, refuse to scan.

### Discovery Methods

| Priority | Method | Role |
|---|---|---|
| 1 | ARP sweep | Primary method for the MVP. |
| 2 | Ping (ICMP) | Deferred; optional backup. |
| Later | Passive listening | Deferred; quieter but more advanced. |

### Safety Guardrails

- Scan only the configured authorized subnet.
- Allow only private address ranges, such as `192.168.x.x`, `10.x.x.x`, and `172.16.x.x` through `172.31.x.x`.
- Enforce a maximum subnet size of `/24` for now.
- Pace probes so the scan does not flood the network.

### Device Identity

The **MAC address is the device identity**, while the IP address is its current network location. A flag records when a MAC address appears randomized, helping avoid treating one phone as many devices.

### Scan Timing and Offline Logic

- Scan every **5 minutes**.
- A device is considered offline only after it is missed on **3 consecutive scans**.
- Offline means **not seen recently**, not definitely gone.

### Known Discovery Limitations

- Wi-Fi client isolation can prevent devices from seeing one another.
- Sleeping phones may not respond.
- Randomized MAC addresses can make one device appear to be several devices over time.
- Without router access, the network is inferred only from the collector's own interface.
- A separate guest network is invisible unless the collector is connected to it.
- With a 5-minute scan interval, detecting a new device may take up to about 5 minutes.

### Discovery Decisions

| Decision | Outcome |
|---|---|
| MVP discovery method | ARP only |
| Scan interval | 5 minutes |
| Offline rule | 3 consecutive missed scans |
| Maximum subnet size | `/24` |
| Data transfer | Collector pushes to backend, authenticated with an API key |

---

## Deployment Model

TraceNest must run inside the home network to monitor it. It cannot observe the local Wi-Fi network from outside.

- It runs on one machine connected to the network. The Ubuntu development machine can be used during development.
- Continuous monitoring will eventually require an always-on machine, such as an old laptop, mini PC, or Raspberry Pi.
- If the machine sleeps or shuts down, scanning stops.
- For the MVP, the dashboard is viewed locally on the home network.

### Later Deployment Improvements

- **Secure remote access:** Use a private VPN such as Tailscale or WireGuard. Avoid opening a router port to the internet.
- **Notifications:** Add email or a messaging app so alerts can reach the operator without requiring them to check the dashboard.

---

## API Contract

The API contract defines what the collector sends to the backend and what the backend returns. It is designed before the database schema because the collector's output determines what the backend needs to store.

### Design Principles

- One scan equals one request.
- The collector reports facts only; the backend decides whether a device is new.
- Use versioned URLs, such as `/api/v1`.
- Make requests idempotent: every scan carries a unique scan ID, so sending the same scan twice does not create duplicates.

### MVP Endpoints

| Method | Path | Used By | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/scans` | Collector | Submit one scan result. |
| `GET` | `/api/v1/devices` | Dashboard | List devices with status. |
| `GET` | `/api/v1/devices/{id}` | Dashboard | Get one device's details and history. |
| `GET` | `/api/v1/health` | Anyone | Confirm that the backend is running. |

Devices are not created through a separate device endpoint. They are created as a side effect of processing scans.

### Scan Payload: Scan-Level Fields

| Field | Meaning |
|---|---|
| `scanId` | Unique UUID generated by the collector for each scan, so a retried scan is not stored twice. |
| `collectorId` | Identifies which collector sent the scan. |
| `subnet` | The network that was scanned. |
| `method` | How devices were found (ARP for the MVP). |
| `startedAt` / `finishedAt` | When the scan ran, in UTC. |

### Scan Payload: Device Entries

Each device seen in a scan has an entry containing:

| Field | Meaning |
|---|---|
| `mac` | Device identity. |
| `ip` | Address at the time of the scan. |
| `seenAt` | When the device answered. |
| `randomizedMac` | Whether the MAC address appears randomized. |
| `hostname` | Optional hostname, if obtainable. |

The API key is sent in a request header, not in the request body.

### Backend Processing Pipeline

1. Authenticate the API key and reject the request if it is invalid.
2. Validate the payload:
   - MAC and IP addresses are well-formed.
   - The IP address is inside the stated subnet.
   - Timestamps are plausible.
   - The subnet is not larger than `/24`.
   - If the scan ID is already stored, return the earlier result and skip the remaining steps.
3. Match each observation to a device by MAC address:
   - An unknown MAC creates a device.
   - A known MAC updates its IP address and last-seen timestamp.
4. Record observations as history.
5. Compare against the previous scan to find missing devices and apply the 3-missed-scans rule.
6. Generate events such as:
   - `DEVICE_DISCOVERED`
   - `DEVICE_WENT_OFFLINE`
   - `DEVICE_REAPPEARED`

Rules and alerts will be attached to the event-processing stage later.

### Responses and Errors

| Situation | Response |
|---|---|
| Success | `201 Created` with a summary of devices seen and new devices. |
| Bad data | `400` with a clear list of problems. |
| Missing or incorrect API key | `401`. |
| Backend problem | `500`. |

If the backend is unreachable, the collector keeps a small local queue and retries later so scans are not lost.

### API Cautions

- Collector and backend clocks may differ. The collector sends UTC timestamps, and the backend also records its own `received_at` time.
- Validate all incoming data even though the collector is maintained as part of the same project.
- A partial or interrupted scan must not cause every unseen device to be marked missing. Use a completeness flag or perform missing-device checks only on finished scans.

### API Decisions Recorded

1. One request per scan, with the whole result sent at once.
2. MAC address is the device identity; its IP address is updated each time.
3. The collector keeps a retry queue for backend downtime.
4. The backend records its own received-at time in addition to collector timestamps.
5. The MVP has four endpoints, with devices created only through scans.

---

## Database Schema

The planned schema contains **seven tables**: five for the MVP and two for later phases. The entity relationship diagram is maintained on the project's Miro board.

| Table | Phase | Purpose | Key Columns |
|---|---|---|---|
| `collectors` | MVP | Registered collectors allowed to send data. | `name`, `api_key_hash`, `last_seen_at` |
| `scans` | MVP | One row per scan received. | `scan_uuid` (unique), `collector_id`, `subnet`, `method`, `started_at`, `finished_at`, `received_at`, `complete` |
| `devices` | MVP | One row per device, identified by MAC. | `mac` (unique), `current_ip`, `hostname`, `randomized_mac`, `status`, `missed_scan_count`, `first_seen_at`, `last_seen_at` |
| `observations` | MVP | Each time a device is seen in a scan. | `scan_id`, `device_id`, `ip`, `seen_at` |
| `events` | MVP | Structured facts such as `DEVICE_DISCOVERED`. | `device_id`, `scan_id`, `type`, `occurred_at` |
| `alerts` | Later | Produced when a rule matches an event. | `event_id`, `rule`, `severity`, `status`, `created_at` |
| `metrics` | Later | Host resource samples. | `collector_id`, `name`, `value`, `recorded_at` |

### Relationships

- A collector sends many scans, and a scan contains many observations.
- A device appears in many observations and has many events.
- An event can be triggered by a scan and can raise alerts.
- A collector reports metrics.

### Schema Design Notes

- `missed_scan_count` implements the 3-missed-scans rule.
- `status` drives the online/offline badge on the dashboard.
- `scans.complete` allows the backend to skip missing-device checks for interrupted scans.
- `api_key_hash` stores a hash of the collector's API key, never the key itself.
- `scans` stores both collector timestamps and the backend's `received_at` time.
- Each scan has a unique `scan_uuid`, ensuring that a retried scan is not stored twice.

---

## Python Collector Design

The collector is planned as a small Python program that runs a loop on the monitoring machine:

**Load configuration → scan → package results → send to backend → wait → repeat.**

The scan ID decision is agreed. The other details in this section are proposals awaiting confirmation.

### Proposed Main Loop

1. **Start:** Load and validate configuration.
2. **Scan:** Find devices on the network with an ARP sweep.
3. **Package:** Shape results into the scan payload defined by the API contract.
4. **Send:** Post the payload to the backend, or save it locally if the backend is unreachable.
5. **Wait:** Wait for the 5-minute scan interval, then repeat.

### Proposed Configuration

| Setting | Purpose |
|---|---|
| Authorized subnet | Safety rule: the collector never scans anything else. |
| Backend URL | Where scan results are sent. |
| API key | Identifies and authenticates the collector to the backend. |
| Collector name | Matches the collector's row in the `collectors` table. |
| Scan interval | Defaults to 5 minutes. |

Settings are planned to load from environment variables or a `.env` file. The API key must never be committed to Git; `.env` should be included in `.gitignore` from the first commit.

### Finding and Validating the Network

Before each scan, the collector reads its network interface and calculates the subnet (for example, `192.168.1.0/24`). It refuses to scan, logs a clear error, and exits if any check fails:

- The interface subnet matches the authorized subnet in configuration.
- The address range is private: `192.168.x.x`, `10.x.x.x`, or `172.16.x.x` through `172.31.x.x`.
- The subnet is no larger than `/24`.

### Running One Scan

An ARP sweep asks every address in the subnet who has it, then collects the MAC address from each device that answers.

Proposed behavior:

- Wait about 2 seconds for replies after the last probe.
- Pause briefly between probes to avoid flooding the network.
- Run two rounds and merge the results because packets to sleeping phones may be lost.
- Use **Scapy** to build and send ARP packets.
- Sending raw packets requires a Linux privilege. Grant that single capability to the Python interpreter instead of running the collector as root. The deployment plan will cover this.

### Building the Payload

For each device that answers, the collector records its MAC address, IP address, and time seen. Every scan receives a unique UUID generated by the collector.

- **Randomized MAC check:** If the second-lowest bit of the MAC address's first byte is set, the address was assigned locally. The collector uses this bit to set `randomizedMac`.
- **Hostname lookup:** Skipped in the MVP because it is slow and unreliable. The field remains optional.

### Sending and Handling Responses

| Response | Meaning | Collector Action |
|---|---|---|
| `201` | Accepted | Done. |
| Connection error or `5xx` | Backend problem | Save to retry queue and try later. |
| `401` | Wrong API key | Do not retry; log a configuration error. |
| `400` | Bad payload | Do not retry; treat as a collector bug. |

### Proposed Retry Queue

- Store unsent scans in a local SQLite file so they survive crashes and reboots.
- Hold at most about **500 scans** (roughly a day and a half).
- When full, drop the oldest scan and log a warning.
- On each cycle, send queued scans first, oldest first, then send the new scan.
- The scan ID makes retries safe: the backend ignores a scan whose ID it has already stored.

### Proposed Module Structure

| Module | Responsibility |
|---|---|
| `config` | Load and validate settings. |
| `network` | Read the interface, compute and validate the subnet. |
| `scanner` | Run the ARP sweep and return raw results. |
| `payload` | Convert results into the API contract's payload shape. |
| `client` | Send data to the API and interpret responses. |
| `queue` | Store and retrieve unsent scans. |
| `main` | Run the loop that ties the modules together. |

The scanner sits behind a simple interface so tests can use a fake scanner that returns fixed devices.

### Proposed Testing

- Unit tests for subnet validation, randomized MAC detection, payload building, and queue ordering/capacity.
- A fake scanner to test the full loop without touching the network.
- Fake backend responses to verify the behavior for `201`, `400`, `401`, and `500`.
- One real scan on the operator's own network after the other tests pass.

### Collector Decisions and Status

| Decision | Status |
|---|---|
| Add scan ID (UUID) to API contract and schema | **Agreed** |
| Use Scapy for ARP sweep | Proposed |
| Run two ARP rounds per scan | Proposed |
| Skip hostname lookup in MVP | Proposed |
| Use SQLite retry queue capped at about 500 scans | Proposed |
| Configure through environment variables or `.env` | Proposed |

---

## Preliminary Domain Model

| Concept | Description |
|---|---|
| Device | Identity (MAC), current IP, first and last seen, optional hostname, and status. |
| Scan / Observation | One record per time a device was seen; source of appearance and disappearance history. |
| Event | A structured fact, such as `DEVICE_DISCOVERED`, `DEVICE_WENT_OFFLINE`, or `DEVICE_REAPPEARED`. |
| Alert | Produced when a rule matches an event, with a severity. |
| Metric | Host resource samples for the later system-monitoring module. |

Observations feed events, and events feed rules that produce alerts. This pipeline is the heart of the backend.

---

## Future Security Detection

Detection will begin with understandable, rule-based logic rather than advanced AI.

Candidate rules:

- An unknown device appears on the network.
- A known device disappears for longer than expected.
- A device appears at unusual hours.
- Repeated failed login attempts occur on the monitored host.
- Unusual connection patterns are observed.

Alerts will carry a severity, and security event history will be retained.

---

## Remaining Planning Steps

| Step | Topic | Status |
|---:|---|---|
| 1 | Requirements and scope | Drafted |
| 2 | Discovery methodology | Agreed |
| 3 | API contract | Agreed |
| 4 | Database schema | Agreed; diagram drawn in Miro |
| 5 | Python collector design | Proposed |
| 6 | Backend layering: controller, service, repository, rules | To do |
| 7 | Event workflow and detection rules | To do |
| 8 | MVP milestones | To do |
| 9 | Testing strategy and deployment plan | To do |

---

## Risks and Limitations

- Discovery depends on network conditions that cannot be fully controlled. Results are observations, not guarantees.
- Detection is not instant; it is bounded by the scan interval.
- Randomized MAC addresses reduce identity accuracy.
- The collector needs elevated privileges, which must be kept minimal.
- A monitoring tool exposed to the internet can itself become a risk. Remote access should go through a VPN.
- TraceNest must not be described as an enterprise-grade security product.

---

## Technology Stack

| Technology | Responsibility |
|---|---|
| Python | Network discovery and data collection. |
| Java and Spring Boot | Backend logic and REST API. |
| PostgreSQL | Persistent storage. |
| React | Monitoring dashboard. |
| Ubuntu | Development and hosting environment. |
| Docker | Containerization. |
| Git and GitHub | Version control and documentation. |

> The stack is not final and should be revisited if planning shows a better fit.

---

## Project Status

TraceNest is currently in the **planning phase**. Requirements, discovery methodology, API contract, and database schema have been agreed at the planning level. The Python collector design is still proposed, and backend layering, event workflow, MVP milestones, testing strategy, and deployment details remain to be planned.

Implementation should begin only after the remaining design decisions are sufficiently clear.
