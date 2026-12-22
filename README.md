# database-service

[![CI](https://github.com/smart-home-automation-system/database-service/actions/workflows/CI.yml/badge.svg)](https://github.com/smart-home-automation-system/database-service/actions/workflows/CI.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=smart-home-automation-system_database-service&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=smart-home-automation-system_database-service)
[![Vulnerabilities](https://sonarcloud.io/api/project_badges/measure?project=smart-home-automation-system_database-service&metric=vulnerabilities)](https://sonarcloud.io/summary/new_code?id=smart-home-automation-system_database-service)

![GitHub Release Date - Published_At](https://img.shields.io/github/release-date/smart-home-automation-system/database-service?style=plastic)
![GitHub Release](https://img.shields.io/github/v/release/smart-home-automation-system/database-service?style=plastic)

---

![GitHub top language](https://img.shields.io/github/languages/top/smart-home-automation-system/database-service?style=plastic)
![Java](https://img.shields.io/badge/java-21-yellow?style=plastic)
![SpringBoot](https://img.shields.io/badge/SpringBoot-4.2.1-blue?style=plastic)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=smart-home-automation-system_database-service&metric=coverage)](https://sonarcloud.io/summary/new_code?id=smart-home-automation-system_database-service)
[![Lines of Code](https://sonarcloud.io/api/project_badges/measure?project=smart-home-automation-system_database-service&metric=ncloc)](https://sonarcloud.io/summary/new_code?id=smart-home-automation-system_database-service)

![GitHub issues](https://img.shields.io/github/issues/smart-home-automation-system/database-service?style=plastic)
![GitHub contributors](https://img.shields.io/github/contributors/smart-home-automation-system/database-service?style=plastic)
![GitHub pull requests](https://img.shields.io/github/issues-pr-raw/smart-home-automation-system/database-service?style=plastic)

![GitHub last commit](https://img.shields.io/github/last-commit/smart-home-automation-system/database-service?style=plastic)
![GitHub commit activity](https://img.shields.io/github/commit-activity/m/smart-home-automation-system/database-service?style=plastic)

---

# Description

Persistence facade for the smart-home-automation-system — the other services do not talk to
the database directly, they go through this one. It stores the **configuration of
Eaton devices** (which data point on which gateway corresponds to which device type in
which room) and the **household registry**: the household members and the Wi-Fi devices
(MAC addresses) that represent them, which `presence-service` reads to tell who is at home,
and each member's **role and rooms**, from which the web dashboard decides what that person
sees - and the **device registry**: every device of the house with its room, its kind and
the way it is reached, which the device services read - and the **calendar of the house**:
which days are days off, by the law and by the household - and the **waste collection
schedule**: the dated collection days of the yearly leaflet of the collection company, who put the bins
out, which reminders were sent and to whom. PostgreSQL is accessed reactively over **R2DBC** (Spring Data R2DBC), the
schema is managed by **Flyway**, and the whole request path is non-blocking (Spring WebFlux
/ Reactor). Domain models come from the shared `smart-home-sdk`.

# Run locally

- Build: `mvn verify` (JDK 21). With a running **Docker** the build also starts a PostgreSQL in
  it (Testcontainers, `postgres:17-alpine`) and runs the migrations, the repositories and the
  API against that throwaway database — the test classes under
  `src/test/java/cloud/cholewa/data/postgres`. Without a Docker those classes are **skipped**,
  not failed: the build stays green and reports them in its count of skipped tests, so a
  change to a migration, an entity or a mapper is only checked on a machine that has one (CI
  does, and fails if it ever does not). The tests never connect to anything but that
  container.
- Ports: local profile `6005` (management `8005`); in the deployed `home` profile the
  service listens on `6200` and Actuator on `8200` like every service in the cluster. The
  ingress routes only 6200, so Actuator is reachable inside the cluster only — that is where
  the Kubernetes probes hit `/actuator/health/{readiness,liveness}` and Prometheus scrapes
  `/actuator/prometheus`.
- Requires a reachable PostgreSQL instance. The connection properties (`database-host`,
  `database-port`, `database-name`, `database-user`, `database-password`) are bound to the
  `database.*` prefix that `cholewa-commons` consumes — the library builds the pooled
  `ConnectionFactory`, this service declares no `DbConfig` of its own. They have placeholder
  defaults and the pool does not open connections eagerly, so the context starts without them
  and fails on the first query instead. Only `database.pool.max-size: 4` is pinned here, as
  this service's share of the 22 backend connections the managed database allows — sized so
  that a rollout, when the old and the new pod each hold a pool, still fits the budget; the
  rest of the pool settings come from the library defaults.
- Flyway derives its JDBC URL from those same properties
  (`jdbc:postgresql://<database-host>:<database-port>/<database-name>`, defaulting to
  `localhost:5432`), so a local run needs no extra flag. Override with `--flyway-url=...`
  only when migrations have to target a different URL than the connection properties
  describe; the deployed environment supplies it explicitly.
- Flyway is enabled in `home`/`local` and disabled in the `test` profile.

# API

Base path `/home` (`spring.webflux.base-path`). Inside the cluster the services call it
directly over k8s DNS (`http://database-service:6200`) — `amx-service` for the Eaton lookup
(`internal.service.database` in its configuration). From outside, `api-gateway-service` routes
`/home/device/configuration/**`, `/home/device/registry/**`, `/home/household/**` and
`/home/calendar/**` here (the device registry and the calendar since the gateway 0.5.0) — all
unauthenticated, like every route of the gateway, the writes included.

| Method | Path | Description |
|---|---|---|
| `POST` | `/home/device/configuration/eaton` | Register an Eaton device configuration (`EatonDeviceConfiguration`: point, room, type, gateway — all four required, `point` in the range 1..99). Returns `201 Created`; an incomplete body or a `point` outside the range returns `400 Bad Request`; a configuration already registered for that point + gateway returns `409 Conflict`. |
| | | *Since the registry (`V13`):* a configuration is stored as a device of the registry (below), so the `type` `other` - which has no kind there - is refused with `400`, and a point a device of the registry already holds is the same `409`. |
| `GET` | `/home/device/configuration/eaton?point=<n>&gateway=<name>` | Look up the configuration for a data point on a gateway. `point` is a number in the range 1..99, `gateway` is `blinds` or `lights`, matched case-insensitively (`amx-service` sends `BLINDS`). Returns `200 OK` with `EatonConfigurationResponse` - its `type` is `temperature sensor`, `blinds`, `light`, `dimmer`, `push button` or `motion sensor` (the last two since HAS-288, for `amx-service` on `smart-home-sdk` 1.9.0 or later); `404 Not Found` when no configuration exists for the pair, or the device there is of a kind the Eaton configuration has no type for; `400 Bad Request` when `point` is outside the range or not a number, or `gateway` is not one of the known values. |

## Device registry

The registry of the devices of the house (`SmartDevice` of `smart-home-sdk` >= 1.8.0): what a
device is, where it is and how it is reached. The device services (weather, blinds, light,
heating) read it; so will the dashboard. **It is the one table of devices**: the Eaton
configuration above is the same rows, seen through the API `amx-service` asks - a device
registered there shows up here, and the other way round. The gateway routes
`/home/device/registry/**` since its 0.5.0 (HAS-225), the writes below included: whoever reaches
the ingress can move or remove an Eaton device, and with it what `amx-service` reads for its
point.

| Method | Path | Description |
|---|---|---|
| `GET` | `/home/device/registry?kind=<kind>&room=<room>&enabled=<true\|false>` | The devices, sorted by room and then by name (ignoring case). Every filter is optional and they combine; `kind` and `room` take the values of the SDK (`opening sensor`, `living room`), in any case; a filter left empty (`kind=`) is a filter not given. `200 OK`, `[]` when nothing matches. `400` for a kind or a room the SDK does not know, or an `enabled` that is not a boolean. |
| `GET` | `/home/device/registry/{id}` | One device by the id the registry gave it. `200 OK`; `404` with the code `NOT_FOUND_DEVICE` for an id nothing is registered under; `400` for an id that is not a number. |
| `POST` | `/home/device/registry` | Registers a device; the body is a `SmartDevice`. `201 Created` with the device and the `id` it got - an `id` in the body is ignored. `400` for a body the model refuses (a required field, a bound - no code), `400` with the code `INVALID_DEVICE` for a device the registry refuses (below), `409` with the code `DEVICE_CONFLICT` when its binding is taken. |
| `PUT` | `/home/device/registry/{id}` | Replaces the device by the body, **whole**: what the body leaves out is gone, and `enabled` is taken from it like everything else. The `id`, the `kind` and the time of registration stay - a body of another kind is a `400` `INVALID_DEVICE`. `200 OK` with the device; `404` `NOT_FOUND_DEVICE`; the refusals of `POST`. |
| `POST` | `/home/device/registry/{id}/enable`, `.../{id}/disable` | Switches one device on or off for the services and leaves the rest of it. `200 OK` with the device; `404` `NOT_FOUND_DEVICE`. |
| `DELETE` | `/home/device/registry/{id}` | Removes the device for good. `204 No Content`; `404` `NOT_FOUND_DEVICE`; `409` `DEVICE_CONFLICT` for an opening sensor that blinds or a gate still name in `openingSensors`. |

```json
[
  {"id": 2, "name": "Kitchen ceiling", "room": "kitchen", "kind": "light", "enabled": false,
   "vendor": "eaton", "eaton": {"gateway": "lights", "point": 44}, "lightKind": "dimmer"},
  {"id": 1, "name": "Office window", "room": "office", "kind": "blinds", "enabled": true,
   "vendor": "shelly",
   "shelly": {"address": "192.0.2.17", "generation": 3, "deviceId": "shelly2pmg3-a1b2c3d4e5f6", "channel": 0},
   "placement": "external", "positioning": true, "openingSensors": [7]}
]
```

What a reader can rely on:

- **A device has exactly one binding** - `shelly`, `eaton`, `bthome`, (since 0.20.0) `inverter`, (since
  0.23.0) `gree`, (since 0.25.0) `blebox`, (since 0.26.0) `hikvision` or (since 0.28.0) `xsense` -
  and the others are not in the JSON at all (not `null`, not `{}`). The schema guarantees the one.
- **The fields of one kind only** (`lightKind`, `placement`, `positioning`) are left out when
  the row has none; a missing `positioning` is "not known", never `false`.
- **`openingSensors` of blinds** (since 0.16.0, SDK 1.11.0, HAS-290) are the ids of the opening
  sensors on their window - in the order sent, two for a window with two sashes. Left out when
  there is none: a window without a sensor, which `blinds-service` takes as closed. Each id is a
  registered opening sensor; a switched-off one is still listed.
- **`openingSensors` of a gate** (since 0.27.0, SDK 1.23.0, HAS-471) are the sensors on the gate itself: a
  `gate` with them is a garage gate whose state `gate-service` reads, a `gate` without one the driveway gate.
  The same list and the same rules as on blinds.
- **A relay with several outputs is a device per channel**, each with its own `id`; they share
  `shelly.address` and `shelly.deviceId` and differ by `shelly.channel` (0 to 3, an output). Since
  0.17.0 (SDK 1.12.0, HAS-260) a `presence sensor` may have a zone as its channel instead - 200 to
  299, as in `presencezone:200` of a Shelly Presence Gen4; any other kind with a zone, or a channel
  of 4 to 199, is `INVALID_DEVICE`. The same Presence may be a `bthome gateway` without a channel
  next to it.
- **`enabled: false` devices are in the answer** unless `enabled=true` is asked for - a service
  that must not use a switched-off device filters.
- **A Bluetooth sensor names no gateway**: `bthome` is its address alone. Any device of the
  kind `bthome gateway` may deliver its readings, and an address is in the registry once.
- **An `appliance`** (since 0.18.0, SDK 1.13.0, HAS-272) is a washing machine, a dryer or a
  dishwasher, registered as the Shelly plug it runs on, with `appliance` - how `appliance-service`
  reads a cycle from the draw of the plug and how it reminds the household:

  ```json
  {"id": 64, "name": "Dishwasher", "room": "kitchen", "kind": "appliance", "enabled": true, "vendor": "shelly",
   "shelly": {"address": "192.0.2.64", "generation": 1, "channel": 0},
   "appliance": {"runningAboveWatts": 20, "idleBelowWatts": 3, "minRunMinutes": 5, "finishedAfterMinutes": 10,
                 "reminderEveryMinutes": 30, "maxReminders": 4, "quietFrom": "22:00", "quietTo": "07:00"}}
  ```

  All eight settings are there for an appliance and none for another kind; the quiet times are a
  local time of the house, `HH:mm`. **A reader of every kind has to know the kind first**: a
  client on an SDK before 1.13.0 that reads the registry without `?kind=` (the dashboard) fails on
  it, so no appliance is registered before such a reader moved.
- **An `inverter`** (since 0.20.0, SDK 1.15.0, HAS-326) is a photovoltaic inverter read by
  `energy-service`, of the vendor `other`, reached by its `inverter` binding alone - the brand, the
  serial number (one device per serial number), what answers for it on the network and the numbers of
  one brand:

  ```json
  {"id": 120, "name": "Inverter", "room": "boiler", "kind": "inverter", "enabled": true, "vendor": "other",
   "inverter": {"brand": "solax", "serialNumber": "H1234567890ABC", "address": "192.0.2.120",
                "registrationNumber": "SABCDEFGHI", "batterySerialNumber": "B1234567890ABC"}}
  ```

  `registrationNumber` is the one of a SolaX dongle, `loggerSerial` the one of the Solarman logger of a
  SOFAR. **The release before 0.20.0 cannot read an inverter**: once one is stored, a rollback answers
  `500` for every read of the whole registry (a read by another kind still works).
- **A `water valve`** (since 0.21.0, SDK 1.16.0, HAS-311) is the smart valve on the water main, read by
  `water-service`: a Shelly of generation 2 or later (the Neo valve is a Shelly X of generation 3) with its
  `deviceId`, on the channel 0, of the vendor `shelly`. No migration - the kind is stored by its name. **The
  release before 0.21.0 cannot read a valve**: register it only after 0.21.0 runs, and never roll back below it.
- **An `air conditioner`** (since 0.23.0, SDK 1.18.0, HAS-378, epic HAS-376) is an indoor unit driven by
  `aircon-service`, of the vendor `gree`, reached by its `gree` binding alone - the IPv4 address of the unit
  and its MAC as the unit gives it (12 hex digits, lower case, no separators). The key of a unit is never
  stored.

  ```json
  {"id": 140, "name": "Air conditioner", "room": "office", "kind": "air conditioner", "enabled": true,
   "vendor": "gree", "gree": {"address": "192.0.2.59", "mac": "02005e0000a1"}}
  ```

  **The release before 0.23.0 cannot read an air conditioner** (nor its vendor): once one is stored, a
  rollback answers `500` for every read of the whole registry (a read by another kind still works) -
  register the units only after 0.23.0 runs, and never roll back below it.
- **An `air quality sensor`** (since 0.25.0, SDK 1.20.0, HAS-425, epic HAS-423) measures the particulate
  matter of the air outside the house for `weather-service`, of the vendor `blebox`, reached by its `blebox`
  binding alone - the IPv4 address of the sensor and the id its `GET /info` gives (12 hex digits, lower case).

  ```json
  {"id": 145, "name": "Air sensor", "room": "garden", "kind": "air quality sensor", "enabled": true,
   "vendor": "blebox", "blebox": {"address": "192.0.2.23", "deviceId": "0123456789ab"}}
  ```

  **The release before 0.25.0 cannot read an air quality sensor** (nor its vendor): once one is stored, a
  rollback answers `500` for every read of the whole registry (a read by another kind still works) -
  register the sensor only after 0.25.0 runs, and never roll back below it.
- **An `intercom` and a `gate`** (since 0.26.0, SDK 1.22.0, HAS-445, epic HAS-442) are read by `gate-service`:
  the intercom is the door station at the gate, of the vendor `hikvision`, reached by its `hikvision` binding
  alone - the IPv4 address of the station and the serial number its `System/deviceInfo` gives (the model, the
  date of manufacture and the serial in one word); the gate is the Shelly that gives the drive of the gate its
  pulse, an ordinary `shelly` device on the channel 0 - its one relay, which `gate-service` switches on and its
  `auto_off` switches off.

  ```json
  {"id": 901, "name": "Intercom", "room": "garden", "kind": "intercom", "enabled": true,
   "vendor": "hikvision", "hikvision": {"address": "192.0.2.93", "serialNumber": "DS-KV0000-WE1(B)0120200101RRA00000001"}}
  ```

  **The release before 0.26.0 cannot read either kind** (nor the vendor): once one is stored, a rollback answers
  `500` for every read of the whole registry (a read by another kind still works) - register them only after
  0.26.0 runs, and never roll back below it.
- **A `smoke detector`, a `co detector` and a `heat detector`** (since 0.28.0, SDK 1.24.0, HAS-457, epic HAS-455)
  are the fire detectors of the house, read by `safety-service`: of the vendor `xsense`, reached by their `xsense`
  binding alone - the serial of the base station they are paired with (`SBS50` and eight upper-case hexadecimal
  digits, its client id on the broker) and the id the base gives the detector (eight upper-case hexadecimal
  digits). The base itself is not a device of the registry.

  ```json
  {"id": 902, "name": "Smoke detector", "room": "kitchen", "kind": "smoke detector", "enabled": true,
   "vendor": "xsense", "xsense": {"stationSerial": "SBS5000000001", "deviceId": "00000006"}}
  ```

  **The release before 0.28.0 cannot read a detector** (nor the vendor): once one is stored, a rollback answers
  `500` for every read of the whole registry (a read by another kind still works) - register them only after
  0.28.0 runs, and never roll back below it.
- **A device of the Eaton configuration has a name the registry gave it** - its room, its
  kind and its point (`Living room temperature sensor 45`) - because a configuration has none.
- A device is addressed by `id` here, unlike a member of the household (by name): it has no
  natural key across the three bindings.

What a writer has to know:

- **The registry ties a device together where the model does not** - a device that breaks one
  of these is a `400` with the code `INVALID_DEVICE`, and `details` says which:
  - exactly one binding;
  - the vendor `eaton` and the `eaton` binding go together and only together; a `shelly`
    binding is of the vendor `shelly`; a `bthome` binding is of `shelly` or `other`;
  - the kind says which bindings it is reached through:

    | kind | bindings |
    |---|---|
    | `blinds`, `light`, `push button` | `shelly`, `eaton` |
    | `opening sensor`, `motion sensor`, `presence sensor`, `temperature sensor` | `shelly`, `eaton`, `bthome` |
    | `weather station` | `bthome` |
    | `bthome gateway` | `shelly` |
    | `appliance` (since 0.18.0) | `shelly` - the plug the appliance runs on |
    | `inverter` (since 0.20.0) | `inverter` - and the `inverter` binding is of this kind alone |
    | `water valve` (since 0.21.0) | `shelly` - of generation 2 or later, on the channel 0 |
    | `air conditioner` (since 0.23.0) | `gree` - and the `gree` binding is of this kind alone |
    | `air quality sensor` (since 0.25.0) | `blebox` - and the `blebox` binding is of this kind alone |
    | `intercom` (since 0.26.0) | `hikvision` - and the `hikvision` binding is of this kind alone |
    | `gate` (since 0.26.0) | `shelly` - the Shelly 1 that pulses the drive of the gate, on the channel 0 (its one relay) |
    | `smoke detector`, `co detector`, `heat detector` (since 0.28.0) | `xsense` - and the `xsense` binding is of these kinds alone |

  - a Shelly channel is an output, 0 to 3, of any kind - or a zone, 200 to 299 (`presencezone:200`),
    of a `presence sensor` alone (since 0.17.0, HAS-260);
  - a Shelly of generation 2 or later comes with its `deviceId` - the id it reports under
    over MQTT. Without it the device could be driven and never heard: the services find the
    device of an event by that id. A Gen1 device has none to give;
  - `lightKind` only on a `light`; `placement` and `positioning` only on `blinds`. None of the
    three is required;
  - `openingSensors` only on `blinds` and `gate`, each id once, no `null`, and each one a registered device
    of the kind `opening sensor` - an id nobody has, or a device of another kind, is named in
    `details`. An id below 1 fails the model (`400` without a code);
  - `appliance` (since 0.18.0, SDK 1.13.0, HAS-272) on an `appliance` and on nothing else, and an
    `appliance` always with it - its eight settings, each required and bounded by the model
    (`400` without a code), and `idleBelowWatts` below `runningAboveWatts`;
  - an `inverter` binding (since 0.20.0, SDK 1.15.0, HAS-326) is of the vendor `other`;
    `registrationNumber` only for the brand `solax`, `loggerSerial` only for `sofar`. Neither is
    required, nor is `address`;
  - the vendor `gree` (since 0.23.0, SDK 1.18.0, HAS-378) with the `gree` binding and the other way round;
  - the vendor `blebox` (since 0.25.0, SDK 1.20.0, HAS-425) with the `blebox` binding and the other way round;
  - the vendor `hikvision` (since 0.26.0, SDK 1.22.0, HAS-445) with the `hikvision` binding and the other way round;
  - the vendor `xsense` (since 0.28.0, SDK 1.24.0, HAS-457) with the `xsense` binding and the other way round.
- **A binding is one device** - `409` with the code `DEVICE_CONFLICT`, and `details` names
  what is taken: a channel of a Shelly by its address, a channel of a Shelly by its MQTT id,
  a point of an Eaton gateway, a Bluetooth address, the serial number of an inverter, the MAC or the address of a Gree unit, the id or the address of a BleBox device, the serial number or the address of a Hikvision station, the base station and the id of an X-Sense detector (one id may repeat on another base). A Shelly without a channel is one device
  as a whole, next to which its channels may still be registered.
- **`PUT` is the whole device, not a patch.** Send everything the device should be; a client
  that edits a device reads it, changes it and sends it back. There is no partial update: the
  model has five required fields, and nothing in it tells "left out" from "cleared".
- **`PUT` without `openingSensors` removes the link** - the list is part of the whole device.
  An opening sensor that blinds or a gate name cannot be removed (`409` `DEVICE_CONFLICT`, `details`
  names each of them with its kind): send them without it first.
- **The kind cannot be changed**: the services keep what they know of a device under its id.
  A device of another kind is removed and registered again. The room, the name, the binding
  and with it the vendor may all change under one id.
- **The registry is the Eaton configuration**: moving an Eaton device to another room changes
  the room `amx-service` reads for the next datagram of its point; removing it leaves the
  point unconfigured (`404` to the lookup), and for a room sensor that is the end of that
  room's temperature readings. A point registered through either API is taken for the other.
- **Calls for one device go one after the other** - every write stores the whole row, as for
  the members of the household.

## Calendar

The calendar of the house (`CalendarDay` of `smart-home-sdk` >= 1.8.0): which days the
household works. The schedules that differ between workdays and days off - the blinds first -
ask for it. A day is a `day off` for one of three reasons, and a `workday` otherwise:

1. **the household added it** (`PUT` below) - the only days that are stored;
2. **it is a statutory holiday of Poland** - computed, never stored: 1 and 6 January, Easter
   Sunday and Monday, 1 and 3 May, Pentecost Sunday, Corpus Christi, 15 August, 1 and 11
   November, 24 (since 2025), 25 and 26 December;
3. **it is a Saturday or a Sunday.**

The gateway routes `/home/calendar/**` since its 0.5.0 (HAS-225).

| Method | Path | Description |
|---|---|---|
| `GET` | `/home/calendar/days?from=<date>&to=<date>` | Every day of the range, in the order of the calendar: `date`, `type` (`workday` / `day off`) and, for a day off, its `reason`. Both dates are required, written `2026-05-01` and nothing else (no time, no offset); the start is included and the end is not. `200 OK`. `400` (no code) for a date that cannot be read, a range that does not start before it ends, one longer than 2 years or one outside the years 2000 to 2099. |
| `PUT` | `/home/calendar/days-off/{date}` | The household adds a day off; the body is `{"reason": "..."}`, required, not blank, at most 100 characters, one line (no control characters); the spaces around it are not stored. **Idempotent**: a day set twice is stored once, with the reason of the second call. `200 OK` with the day as the calendar now answers it. `400` (no code) for a date that cannot be read or lies outside 2000 to 2099, and for a body without a reason. |
| `DELETE` | `/home/calendar/days-off/{date}` | Takes back a day the household added. `204 No Content`; `404` with the code `NOT_FOUND_DAY_OFF` when the day is not stored. |

```json
[ { "date": "2026-04-30", "type": "workday" },
  { "date": "2026-05-01", "type": "day off", "reason": "Labour Day" },
  { "date": "2026-05-02", "type": "day off", "reason": "Saturday" } ]
```

What a client has to know:

- **Read `type`, not `reason`.** The reason is text for people - what the household wrote, the
  English name of the holiday, or `Saturday` / `Sunday` - and may be reworded. It does not say
  which of the three made the day a day off.
- **The reason of the household comes first**: a holiday or a Saturday it added reads with its
  reason. Taken back, the day is a day off again by its rule, under the name of the rule.
- **A holiday or a weekend cannot be made a workday.** They are not stored, so a `DELETE` of
  one is the `404` - and the day stays a day off.
- **A workday carries no `reason`** - the field is left out.
- **The holidays are those of the law as it stands**: Epiphany counts from 2011 and Christmas
  Eve from 2025, the years they became days off. A holiday added by a later law needs a release.

## Waste collections

The waste collection schedule of the house (HAS-624, epic HAS-622; `WasteCollection`,
`WasteCollectionEntry` and `WasteFraction` of `smart-home-sdk` >= 1.32.0): the dated
collection days of the yearly leaflet of the collection company, each with what is collected -
`mixed`, `selective` (paper, glass, metals and plastics as one fraction), `bio`, `bulky`,
`textiles`, `christmas trees`. Stored as days, never as a rule: holidays move collections.
A year is written whole by the `waste-schedule` skill from a photo of the leaflet; single days
are corrected by the dashboard. `notification-service` reads it to remind the household.
Below the routed `/home/household/**`, so reachable through the gateway, every method.

| Method | Path | Description |
|---|---|---|
| `GET` | `/home/household/waste/collections?from=<date>&to=<date>` | The collection days of the range, in the order of the calendar: `date` and `fractions` (in the order they were written). Both bounds are optional, written `2027-01-11` and nothing else; the start is included and the end is not. Without `from` the range starts on 1 January of the current year of the house (Europe/Warsaw, `household.waste.zone`), without `to` it ends with the year of its start. `200 OK`, `[]` for a range without days. `400` (no code) for a date that cannot be read, a range that does not start before it ends or one outside the years 2000 to 2099. |
| `PUT` | `/home/household/waste/schedule/{year}` | Replaces the year whole, in one statement: the body is a list of `WasteCollectionEntry` (`{"date": "2027-01-11", "fractions": ["mixed", "selective", "bio"]}`); a stored day the body leaves out is removed, a day it names is written, a day stored already keeps its row (its marks). An empty list clears the year. `204 No Content`. `400 INVALID_WASTE_SCHEDULE` with the reason in `details` for a day outside `{year}`, a day listed twice, a day without a date or without a fraction, a fraction listed twice on a day, more than 120 days, a year outside 2000 to 2099 - and then nothing is written. A fraction the SDK does not know is `400` without a code. |
| `PUT` | `/home/household/waste/collections/{date}` | Creates or replaces one day; the body is `{"fractions": [...]}` (a record of this service - the day is in the path). A day stored already keeps its row. `200 OK` with the day as it is stored. `400 INVALID_WASTE_SCHEDULE` for no fraction, one listed twice or a year outside 2000 to 2099. |
| `DELETE` | `/home/household/waste/collections/{date}` | Removes one day. `204 No Content`; `404 NOT_FOUND_WASTE_COLLECTION` when the day is not stored. |
| `PUT` | `/home/household/waste/collections/{date}/put-out?member=<name>` | The bins of the day are out, said by a member (since 0.31.0, HAS-625): stores `putOutAt` and `putOutBy` (the name as the registry spells it). The first confirmation stays - a second one, by anybody, changes nothing. The member must exist; role, permissions and being switched on are not judged. `204 No Content`; `404 NOT_FOUND_HOUSEHOLD_MEMBER` for no member of that name (ignoring case), `404 NOT_FOUND_WASTE_COLLECTION` for a day not stored. |
| `DELETE` | `/home/household/waste/collections/{date}/put-out` | The undo: clears `putOutAt` and `putOutBy`, the reminder marks stay. `204 No Content`, also when nothing was confirmed; `404 NOT_FOUND_WASTE_COLLECTION` for a day not stored. |
| `PUT` | `/home/household/waste/collections/{date}/reminded?kind=advance\|evening` | The mark of `notification-service` that it sent that reminder of the day (since 0.31.0): `advanceRemindedAt` or `eveningRemindedAt`. Set once - the first time stays, so a repeat after a cut-off changes nothing. `204 No Content`; `404 NOT_FOUND_WASTE_COLLECTION` for a day not stored; `400` (no code) for another `kind` (lower case only). |
| `GET` | `/home/household/waste/recipients` | The members the reminders go to (since 0.31.0), as the registry spells their names now, ordered ignoring case. `200 OK`, `[]` for none. |
| `PUT` | `/home/household/waste/recipients` | Replaces the list whole; the body is a list of names (`["Anna", "Jan"]`), matched ignoring case. `200 OK` with the list as stored; `[]` clears it. `400 INVALID_WASTE_RECIPIENTS` with the name in `details` for a name of nobody, a member switched off, a member named twice (whatever the case), a missing or blank name, more than 20 names - and then nothing is written. |

```json
[ { "date": "2027-01-11", "fractions": ["mixed", "selective", "bio"],
    "putOutAt": "2027-01-10T19:42:05.123456", "putOutBy": "Anna",
    "advanceRemindedAt": "2027-01-09T18:00:01.5", "eveningRemindedAt": "2027-01-10T19:00:02.25" },
  { "date": "2027-04-24", "fractions": ["bulky"] } ]
```

What a client has to know:

- **The marks of a day** (`putOutAt`, `putOutBy`, `advanceRemindedAt`, `eveningRemindedAt` of the SDK model, since
  0.31.0) are the local time of the house (Europe/Warsaw), with fractions of a second. A mark not set is left out of the
  answer - unknown, never "not done". A rewrite of the year or of the day keeps them.
- **`putOutBy` is history**: the name as spelt when the member pressed, kept through a later rename or removal.
- **The recipients are members**: one removed from the registry leaves the list by itself; one switched off later stays
  on it (`notification-service` sends nothing to them and warns).
- **The codes `INVALID_WASTE_SCHEDULE`, `NOT_FOUND_WASTE_COLLECTION` and `INVALID_WASTE_RECIPIENTS` are contract**:
  the dashboard words them.
- **A new fraction is not additive**: a reader of the schedule that does not know it fails on the whole range, so
  no day is stored with it before this service, `notification-service` and the dashboard know it.

## Household registry

Members are addressed by **name** and their devices by **MAC address**: both are unique in
the database, so a client never has to look up a surrogate id. Bodies are the
`smart-home-sdk` models `HouseholdMember` (name 3–50 characters, phone in the international
**E.164** format without spaces or dashes, e.g. `+48505602702` — it is an SMS recipient, and
formatting it for display is up to the client) and
`MemberPhoneDetails` (name up to 50 characters, MAC lowercase and colon-separated, e.g.
`aa:bb:cc:dd:ee:ff`); a body breaking those rules returns `400 Bad Request`.

Since 0.9.0 a member also has a **role** (`admin` or `resident`) and **rooms** (names of
`RoomName`, e.g. `office`, `living room`) — what the web dashboard shows that person:

```json
{ "name": "Anna", "phone": "+48505602702", "active": true,
  "role": "admin", "rooms": ["sanctum", "office"],
  "devices": [ { "name": "iPhone", "mac": "aa:bb:cc:dd:ee:ff" } ] }
```

- A member always has a role; one registered without it is a `resident`.
- The rooms come back in the order they were given — the order they are shown in. **A member
  without rooms has no `rooms` field at all** (empty lists are left out, like `devices`): read
  a missing `rooms` as none.
- A member can also have **permissions** — what they may do in the dashboard beyond their
  role, e.g. `"permissions": ["heating_switch"]`: the switch of the heating of the whole house
  on their own page; `amplifier_unlock` (since 0.29.0, SDK 1.26.0, HAS-510): the button that
  unhangs the amplifier after a loss of the grid. Nobody has one until it is granted; like the rooms, an empty list is left
  out of the answer. A permission decides what the dashboard offers and nothing more — no
  service checks it.
- Each of the four things an update could change by accident has an operation of its own:
  `active` (activate / deactivate), the rooms (`PUT …/rooms`), the permissions
  (`PUT …/permissions`) and the devices. `PATCH` changes the name, the phone and — only when
  the body names one — the role.
- Send the changes of one member **one after the other**: each call writes the whole member
  from what it read a moment before, so a `PATCH` and a `PUT …/rooms` running at the same
  time can undo each other.

| Method | Path | Description |
|---|---|---|
| `GET` | `/home/household` | All members sorted by name, each with its `role`, `rooms` and `devices`. `200 OK` with `[]` while the registry is empty. |
| `GET` | `/home/household/profiles` | What the web dashboard needs, and nothing else: the **active** members sorted by name, each with `name`, `role`, `rooms` and `permissions` (`HouseholdProfile`; `rooms` and `permissions` left out when empty) — **no phone, no devices**. This is the read every browser in the house makes; a member who is switched off is not in it. `200 OK` with `[]` when nobody is active. |
| `POST` | `/home/household/member` | Register a member (`HouseholdMember`; `devices` in the body are ignored). Always created active; a `resident` unless the body says `"role": "admin"`; with the `rooms` and the `permissions` of the body, if any. `201 Created`; `409 Conflict` when the name (in any letter case — `anna` clashes with `Anna`) or the phone is taken; `400` for an unknown role, room or permission, or a room or a permission listed twice. |
| `PATCH` | `/home/household/member/{name}` | Change a member's name and phone, and the role when the body has one — without `role` (or with `null`) the member keeps theirs. Keeps the member's activity, rooms and permissions — `active`, `rooms` and `permissions` in the body are ignored. `200 OK` with the member, their rooms and devices; `404` for an unknown member; `409` when the new name (in any letter case) or phone belongs to another member — changing only the case of the own name is fine; `400` for an unknown role. |
| `PUT` | `/home/household/member/{name}/rooms` | Replace the member's rooms with the list in the body — a JSON array of room names in display order, e.g. `["sanctum", "office"]`; `[]` leaves the member without rooms. `200 OK` with the member; `404` for an unknown member; `400` for an unknown room, a room listed twice, `null` among them, or a body that is not an array. |
| `PUT` | `/home/household/member/{name}/permissions` | Replace the member's permissions with the list in the body — a JSON array of `MemberPermission` values, e.g. `["heating_switch"]`; `[]` takes them all away. `200 OK` with the member; `404` for an unknown member; `400` for an unknown permission, one listed twice, `null` among them, or a body that is not an array. |
| `DELETE` | `/home/household/member/{name}` | Remove a member together with their devices. `204 No Content`; `404` for an unknown member. |
| `POST` | `/home/household/member/{name}/activate` | Mark a member active. `200 OK` with the member and their devices; `404` for an unknown member. |
| `POST` | `/home/household/member/{name}/deactivate` | Mark a member inactive, e.g. while away for longer. `200 OK` with the member and their devices; `404` for an unknown member. |
| `POST` | `/home/household/member/{name}/device` | Register a device of the member (`MemberPhoneDetails`). `201 Created`; `404` for an unknown member; `409` when the MAC is already registered or the member already has a device of that name. |
| `PATCH` | `/home/household/member/{name}/device?mac=<mac>` | Change the name and MAC of the member's device. `200 OK`; `404` for an unknown member or device; `409` as above. |
| `DELETE` | `/home/household/member/{name}/device?mac=<mac>` | Remove the member's device. `204 No Content`; `404` for an unknown member or device. |
| `GET` | `/home/household/push-config` | The public VAPID key the installed application subscribes its browser with (since 0.18.0, HAS-272): `{"publicKey": "..."}` - `{}` when the deployment has none (`household.push.public-key`, in the manifest the environment variable **`HOUSEHOLD_PUSH_PUBLICKEY`** - a misspelt name binds nothing and leaves the answer `{}` without an error), and the application then offers no push. `200 OK`. |
| `GET` | `/home/push-subscriptions?members=` (limits) | Names are split on commas and matched as sent, without trimming: a member whose name holds a comma cannot be asked for, ` Ola` with a space matches nobody. |
| `PUT` | `/home/household/member/{name}/push-subscriptions` | Store the Web Push subscription of a browser of the member (`PushSubscription`: `endpoint` https, `keys` `p256dh` and `auth` base64url, optional `userAgent`; a `createdAt` in the body is ignored). **Upsert by the endpoint**: a browser that subscribes again replaces what it said, and one that subscribes for another member is from then on that member's. `200 OK` with the stored subscription; `404` for an unknown member; `409` with `MEMBER_SWITCHED_OFF` for a member who is switched off; `400` (no code) for a body the model refuses. |
| `DELETE` | `/home/household/member/{name}/push-subscriptions?endpoint=<endpoint>` | Remove a subscription of the member. `204 No Content`, also when the member had none of that endpoint (a browser may unsubscribe twice); `404` for an unknown member; `400` without an endpoint. |
| `GET` | `/home/push-subscriptions?members=<name>,<name>` | **Inside the cluster only** - not routed by the gateway: the subscriptions of the named members who are switched on, keys included, in the order they were stored; the read of `notification-service`. Names in any letter case; a name the registry does not know names nobody. `200 OK`, `[]` when there is none; `400` without a name, with an empty one or with more than 20. |
| `GET` | `/home/household/member/{name}/requests` | The household requests of the member (since 0.22.0, HAS-409, `MemberRequest` of SDK 1.17.0): the open ones, oldest first; `?done=true` adds those done in the last 30 days. `200 OK`, `[]` when there is none; `404` with `NOT_FOUND_HOUSEHOLD_MEMBER` for an unknown member. |
| `POST` | `/home/household/member/{name}/requests` | Add a request for the member. Only `text` (stripped of the spaces around it, 1-100, one line) and `author` (a member switched on, in any letter case - stored as the registry spells it) are read; the rest of the body is ignored. `201 Created` with the stored request; `400` with `INVALID_REQUEST` and the reason in `details` (no text, more than one line, too long, an author who is no member switched on); `404` for an unknown member; `409` with `MEMBER_SWITCHED_OFF` for a recipient who is switched off. Each write also deletes the done requests of that member older than 30 days (since 0.24.0 only those whose authors were told). |
| `PUT` | `/home/household/member/{name}/requests/{id}/done?member=<who>` | Tick the request off: `doneAt` now, `doneBy` the member given (a member switched on, else `400 INVALID_REQUEST`). Done twice keeps the first time. Ticked off by its own author it is announced at once (`doneAnnouncedAt` set with `doneAt`, since 0.24.0) - nobody is told about their own tick. `200 OK` with the request; `404` with `NOT_FOUND_REQUEST` when the id is not on the list of this member. |
| `DELETE` | `/home/household/member/{name}/requests/{id}` | Remove the request. `204 No Content`; `404` with `NOT_FOUND_REQUEST` when the id is not on the list of this member. |
| `GET` | `/home/household/requests?pending=true` | The read of `notification-service` at 08:00: every open request not yet texted (`sentAt` and `doneAt` empty) of every member switched on, one flat list by member and oldest first. `200 OK`, `[]` when there is none; `pending=false` is `400 INVALID_REQUEST`. Below the routed `/household`, so reachable through the gateway - the texts of the household, LAN / VPN only. |
| `PUT` | `/home/household/requests/sent` | The requests `notification-service` texted - a JSON array of ids (1 to 500): `sentAt` now on those not sent yet; an id sent before or unknown is skipped, so a repeat after a cut-off changes nothing. `200 OK` with the number marked; `400` for an empty list, a `null` id (`INVALID_REQUEST`) or more than 500 ids. |
| `GET` | `/home/household/requests/done-to-announce` | The reads of the reminders and the announcements of `notification-service` (since 0.24.0, HAS-415, SDK 1.19.0): the requests ticked off whose authors were not told yet (`doneAt` set, `doneAnnouncedAt` empty), whoever their member is now, the oldest tick first. `200 OK`, `[]` when there is none. |
| `GET` | `/home/household/requests/to-remind?remindedBefore=<local time>` | The open texted requests (`sentAt` set, `doneAt` empty) of every member switched on, by member and oldest first - the evening reminder. With `remindedBefore` (ISO local date and time, `2026-11-10T00:00`; an offset is refused) only those not reminded since then, so a repeat of the same evening reminds nobody twice. `200 OK`; `400 INVALID_REQUEST` for a time that cannot be read. |
| `GET` | `/home/household/requests/stale?sentBefore=<local time>` | The open requests texted before `sentBefore` (required, ISO local date and time) of every member switched on whose authors were never told they are still open. `200 OK`; `400 INVALID_REQUEST` without the time or for one that cannot be read. |
| `PUT` | `/home/household/requests/reminded` | The reminders `notification-service` sent - a JSON array of ids (1 to 500), as `/sent`: `remindedAt` now on the open texted ones (it moves on every evening); an id done, never texted or unknown is skipped. `200 OK` with the number marked; `400` as `/sent`. |
| `PUT` | `/home/household/requests/done-announced` | The authors told a request was ticked off: `doneAnnouncedAt` now on the done ones not announced yet - once. `200 OK` with the number marked; `400` as `/sent`. |
| `PUT` | `/home/household/requests/stale-announced` | The authors told a request is still open: `staleAnnouncedAt` now on the texted ones not announced yet - once. `200 OK` with the number marked; `400` as `/sent`. |
| `DELETE` | `/home/push-subscriptions?endpoint=<endpoint>` | **Inside the cluster only** - not routed by the gateway: `notification-service` removes a subscription its push service answered 404 or 410 for (since 0.19.0, HAS-276) - by the endpoint alone, whoever it belonged to. `204 No Content`, also when it was gone already; `400` without an endpoint, with a blank one or one above 2000 characters. |

The `mac` query parameter is matched case-insensitively (`AA:BB:…` finds `aa:bb:…`).

**Which MAC address to register.** Phones hide their hardware address on Wi-Fi, so register
the address the phone actually uses **on the home network**, as the UniFi controller shows it
for that client:

- **iPhone / iPad** — Settings → Wi-Fi → ⓘ next to the home network → *Private Wi-Fi
  Address*. Keep it on **Fixed** (the address then stays stable for that network) and do
  **not** switch the home network to *Rotating* (iOS 18): a rotating address changes over
  time and the member would stop being recognised.
- **Android 10+** — uses a stable randomized address per network by default (*Use randomized
  MAC*); leave that setting as it is for the home network and register the address shown in
  the network details.

Forgetting and re-joining the network can give the phone a new address — update the device
then (`PATCH …/device?mac=<old>`).

Errors are rendered through `cholewa-commons`' `GlobalErrorExceptionHandler`, so failures
come back in the shared `Errors` JSON contract. An error of the domain also carries a `code` —
a stable name of the cause, for a caller that has to tell errors apart without parsing text:

```json
{ "errors": [ { "message": "Device configuration not found",
                "details": "Device not found for point: 7 on gateway: blinds",
                "code": "NOT_FOUND_DEVICE_CONFIGURATION" } ] }
```

| `code` | Status | When |
|---|---|---|
| `NOT_FOUND_DEVICE_CONFIGURATION` | 404 | no Eaton configuration for the point + gateway |
| `CONFIGURATION_EXIST` | 409 | a configuration is already registered for the point + gateway |
| `UNKNOWN_GATEWAY` | 400 | `gateway` is not one of the known values |
| `NOT_FOUND_HOUSEHOLD_MEMBER` | 404 | no member of that name |
| `HOUSEHOLD_CONFLICT` | 409 | the name or the phone belongs to another member |
| `INVALID_HOUSEHOLD_MEMBER` | 400 | the rooms list a room twice, or contain `null`; the same for the permissions |
| `MEMBER_SWITCHED_OFF` | 409 | a push subscription or a household request for a member who is switched off (since 0.18.0; the requests since 0.22.0) |
| `NOT_FOUND_REQUEST` | 404 | the household request is not on the list of the member named in the path (since 0.22.0) |
| `INVALID_REQUEST` | 400 | a household request the rules refuse - no text, more than one line, above 100 characters, an author or a member ticking it off who is no member switched on, an empty list of ids sent (since 0.22.0) |
| `NOT_FOUND_MEMBER_DEVICE` | 404 | the member has no device with that MAC |
| `DEVICE_EXIST` | 409 | the MAC is registered already, or the member has a device of that name |
| `NOT_FOUND_DEVICE` | 404 | no device of the registry under that id |
| `INVALID_DEVICE` | 400 | a device the model accepts and the registry does not: no binding or two, a binding that is not of the vendor or of the kind, a Shelly of generation 2 or later without its `deviceId`, a field of another kind, a change of the kind, `openingSensors` that are no registered opening sensors (or repeat one, or hold `null`), a Shelly channel of 4 to 199 or a zone (200 to 299) on any kind but `presence sensor`, an `appliance` without its settings or settings on another kind, an `idleBelowWatts` not below `runningAboveWatts`, an `inverter` binding of a named vendor or with a number of the other brand, a `water valve` on a Shelly of the first generation or on a channel other than 0, a `gree` binding of another vendor or the vendor `gree` with another binding, a `blebox` binding of another vendor or kind, or the vendor `blebox` with another binding, a `hikvision` binding of another vendor or kind, or the vendor `hikvision` with another binding, a `gate` without the channel 0, an `xsense` binding of another vendor or kind, or the vendor `xsense` with another binding |
| `DEVICE_CONFLICT` | 409 | the binding of the device is taken by another device of the registry; or the device is an opening sensor that blinds or a gate still name, and cannot be removed |
| `NOT_FOUND_DAY_OFF` | 404 | the household added no day off on that date - a holiday and a weekend are days off without being stored |
| `INVALID_WASTE_SCHEDULE` | 400 | a waste collection year or day the rules refuse - a day outside the year, listed twice, without a fraction, a fraction twice, a year outside 2000 to 2099 (since 0.30.0) |
| `NOT_FOUND_WASTE_COLLECTION` | 404 | no waste collection is stored on that day - for its removal and its marks (since 0.30.0) |
| `INVALID_WASTE_RECIPIENTS` | 400 | a list of waste reminder recipients the rules refuse - a name of nobody, a member switched off, a member twice, a blank name, more than 20 (since 0.31.0) |

The codes are API: a caller may branch on them, so they do not change without their callers.
`message` and `details` are for people and may be reworded. Every other error — a rejected
body or parameter, an unknown path, an unexpected failure — has no `code`, which is how a 404
of the routing differs from "no such record". That includes a role or a room the registry
does not know: the value fails while the body is read, and the answer is a `400` naming it —

```json
{ "errors": [ { "message": "Malformed request body", "details": "Unexpected value 'attic'" } ] }
```

# Database

- **Access:** reactive, via `r2dbc-postgresql` and Spring Data R2DBC repositories.
- **Migrations:** Flyway (JDBC driver) from `src/main/resources/db/migration`. The build
  applies all of them to an empty PostgreSQL in Docker, and runs the ones that change existing
  rows over rows an earlier version would have left (see Run locally).
- **Schema:** one table of devices, `devices` (`V13`, below). The Eaton configuration lived in
  `eaton_devices` until then (and in `device_configuration` before `V6`); `V13` copied its
  rows into `devices`, and `V14` dropped `eaton_devices` - after copying what a version before
  `V13` could still have stored there in the meantime.
- **Calendar** (`V15`): `days_off` - `date` (the primary key), `reason` (not blank, at most 100
  characters) and `created_at`. Only the days the household added; the holidays and the
  weekends are worked out by the service.
- **Waste collections** (`V28`): `waste_collections` - `date` (the primary key), `fractions`
  (`TEXT[]` of the `WasteFraction` constant names, 1 to 6 - `waste_collections_fractions_count`,
  none `NULL` - `waste_collections_fractions_no_null`) and `created_at` (the local time of the house); since `V29`
  (HAS-625) the marks `put_out_at`, `put_out_by` (set together - `waste_collections_put_out_together`, the name 3 to 50
  characters), `advance_reminded_at` and `evening_reminded_at`, all nullable. `waste_recipients` (`V29`) - `member_id`
  (the primary key, referencing `household_members`, `ON DELETE CASCADE`) and `created_at`.
- **Constraints of an Eaton point** (`V7` on the old table, `V13` on `devices`): `(gateway,
  point)` is unique — it is the natural key of an Eaton
  device. Every gateway numbers its own devices, so the same `point` on a *different*
  gateway is perfectly valid and stays allowed; only the exact pair cannot repeat. `point`
  is additionally checked to be within `1..99`, the range an Eaton gateway addresses.
  A duplicate pair surfaces as `409` and an out-of-range `point` as `400`, not `500` —
  see the API table.
- **Device registry** (`V13`): `devices` - `name`, `room`, `kind`, `vendor`, `enabled`, the
  three bindings as columns (`shelly_address`, `shelly_generation`, `shelly_device_id`,
  `shelly_channel`; `eaton_gateway`, `eaton_point`; `bthome_address`) and `light_kind`, `placement`, `positioning`, and since `V16` `opening_sensors` (`BIGINT[]`, never `NULL`, `{}` by default; only blinds and, since `V26`, gates hold ids - `devices_opening_sensors_of_blinds_and_gates` - and none is `NULL` - `devices_opening_sensors_no_null`). Checks: exactly one binding
  is filled, a binding is whole or absent, the vendor `EATON` goes with the Eaton binding and
  with no other, `light_kind` only on a light, `placement` and `positioning` only on blinds,
  and the bounds of the SDK models (address, generation 1..4, channel 0..3, or since `V17`
  200..299 when the kind is `PRESENCE_SENSOR`; point 1..99, the
  two id formats, the Bluetooth address). Unique: a channel of a Shelly, by its address
  (`devices_shelly_address_channel_uq`) and by the id it reports over MQTT
  (`devices_shelly_device_id_channel_uq`) - both indexes on `COALESCE(shelly_channel, -1)`,
  so a Shelly without a channel counts as one; a point of an Eaton gateway
  (`devices_eaton_gateway_point_uq`); a Bluetooth sensor, by its address
  (`devices_bthome_address_uq`).
- **Appliances** (`V18`): eight nullable columns of `devices`, `appliance_running_above_watts`
  to `appliance_max_reminders` (`INT`) and `appliance_quiet_from` / `appliance_quiet_to`
  (`TIME`, to the minute). All filled exactly when the kind is `APPLIANCE`
  (`devices_appliance_of_appliances`), within the bounds of the SDK (`devices_appliance_range`),
  idle below running (`devices_appliance_idle_below_running`).
- **Push subscriptions** (`V19`): `push_subscriptions` - `member_id` (`ON DELETE CASCADE`),
  `endpoint` (unique - `push_subscriptions_endpoint_uq`, https only), `p256dh` and `auth`
  (base64url of the lengths a browser gives), `user_agent`, `created_at`, and `last_used_at`
  for the sender to come (HAS-276), empty until then. A table of its own, never a column of
  `household_members`.
- **Household requests** (`V21`, HAS-409): `member_requests` - `member_id` (`ON DELETE CASCADE`; by id, not by name - the name is unique by an index on `upper(name)`, which a foreign key cannot reference, and the id keeps the list through a rename), `text` (one line of 1-100 with something else than spaces - `member_requests_text_one_line`), `author` and `done_by` (names as the registry spelled them when written, 3-50 - `member_requests_names`), `created_at`, `sent_at`, `done_at` (with `done_by`, or neither - `member_requests_done_together`); an index on `(member_id, done_at)`. A table of its own, never a column of `household_members`. Since `V23` (HAS-415) the marks of the reminders and the announcements - `reminded_at`, `done_announced_at`, `stale_announced_at`, each only where it may stand (`member_requests_marks`: announced done of a done request, the other two of a texted one); the requests done before `V23` count as announced.
- **Inverters** (`V20`, HAS-326): the inverter binding as six nullable columns of `devices`,
  `inverter_brand`, `inverter_serial_number`, `inverter_address`, `inverter_registration_number`,
  `inverter_logger_serial` (`BIGINT`) and `inverter_battery_serial_number`, told by the serial
  number - `devices_one_binding` counts four bindings since. The binding is whole or absent
  (`devices_inverter_binding_whole`), there exactly when the kind is `INVERTER`
  (`devices_inverter_of_inverters`), of the vendor `OTHER` (`devices_inverter_vendor`), the numbers of
  one brand with that brand (`devices_inverter_brand_fields`), within the bounds of the SDK
  (`devices_inverter_format`); an inverter by its serial number once
  (`devices_inverter_serial_number_uq`).
- **Air conditioners** (`V22`, HAS-378): the Gree binding as two nullable columns of `devices`,
  `gree_address` and `gree_mac`, told by the MAC - `devices_one_binding` counts five bindings since. The
  binding is whole or absent (`devices_gree_binding_whole`), there exactly when the kind is
  `AIR_CONDITIONER` (`devices_gree_of_air_conditioners`) and exactly when the vendor is `GREE`
  (`devices_gree_vendor`), within the bounds of the SDK (`devices_gree_format`); a unit by its MAC once
  (`devices_gree_mac_uq`) and by its address once (`devices_gree_address_uq`).
- **Air quality sensors** (`V24`, HAS-425): the BleBox binding as two nullable columns of `devices`,
  `blebox_address` and `blebox_device_id`, told by the id - `devices_one_binding` counts six bindings since.
  The binding is whole or absent (`devices_blebox_binding_whole`), there exactly when the kind is
  `AIR_QUALITY_SENSOR` (`devices_blebox_of_air_quality_sensors`) and exactly when the vendor is `BLEBOX`
  (`devices_blebox_vendor`), within the bounds of the SDK (`devices_blebox_format`); a sensor by its id once
  (`devices_blebox_device_id_uq`) and by its address once (`devices_blebox_address_uq`).
- **Intercoms** (`V25`, HAS-445): the Hikvision binding as two nullable columns of `devices`,
  `hikvision_address` and `hikvision_serial_number`, told by the serial number - `devices_one_binding` counts seven
  bindings since. The binding is whole or absent (`devices_hikvision_binding_whole`), there exactly when the kind is
  `INTERCOM` (`devices_hikvision_of_intercoms`) and exactly when the vendor is `HIKVISION` (`devices_hikvision_vendor`),
  within the bounds of the SDK (`devices_hikvision_format`); a station by its serial number once
  (`devices_hikvision_serial_number_uq`) and by its address once (`devices_hikvision_address_uq`). The kind `GATE` is a
  Shelly row and has no column of its own.
- **Fire detectors** (`V27`, HAS-457): the X-Sense binding as two nullable columns of `devices`,
  `xsense_station_serial` and `xsense_device_id`, told by the serial of the base - `devices_one_binding` counts eight
  bindings since. The binding is whole or absent (`devices_xsense_binding_whole`), there exactly when the kind is one
  of `SMOKE_DETECTOR`, `CO_DETECTOR`, `HEAT_DETECTOR` (`devices_xsense_of_detectors`) and exactly when the vendor is
  `XSENSE` (`devices_xsense_vendor`), within the bounds of the SDK (`devices_xsense_format`); a detector by its pair of
  the base and the id once (`devices_xsense_detector_uq`).
- **Household registry** (`V8`–`V10`): `household_members` (`name` unique ignoring letter case
  since `V10`, `phone` unique, phone
  checked to be E.164 since `V9` — `V8` stored `xxx-xxx-xxx` and `V9` converted the existing
  numbers to `+48…`; `active` defaulting to true) and `member_devices` (`mac` unique across the whole
  registry and format-checked, device `name` unique per member, `member_id` with
  `ON DELETE CASCADE`). The `active` and `created_at` defaults are set in the mappers, not
  left to the column defaults: Spring Data R2DBC writes every column of an entity, nulls
  included, so a column default would never apply.
- **Role and rooms** (`V11`): `household_members.role` (`ADMIN` / `RESIDENT`, checked; the
  column default `RESIDENT` is what made every member registered before a resident) and
  `household_members.rooms`, an **array column** (`TEXT[]`) holding the `RoomName` constants in display
  order — the rooms of a member are only ever read and replaced as a whole. The schema refuses
  a `NULL` among them; that a room is listed once is checked by the service, which can say so
  in its answer.
- **Permissions** (`V12`): `household_members.permissions`, an array column like the rooms,
  holding the `MemberPermission` constants (`HEATING_SWITCH`, `AMPLIFIER_UNLOCK` since 0.29.0 - no
  migration); empty for every member until one is granted.
