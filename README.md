# AuthHack

Velocity plugin that lets players who logged in on the AuthHack website join without a Mojang
session. When a player connects, the plugin asks the AuthHack backend whether that username
logged in on the website from the same IP within the last hour. If so, Mojang authentication is
skipped and the player gets the UUID the backend has on file; otherwise the normal login applies.

## Prerequisites

- [Velocity](https://papermc.io/software/velocity) 3.1 or newer (tested on 3.4.0 and 4.3.1)
- The [AuthHack backend](https://git.nqind.com/Noorquacker/authhack-backend), which handles the
  Nextcloud OAuth2 login and answers the plugin's checks

## Configuration

On first start the plugin writes `plugins/authhack/config.properties` and stays disabled until
both values are set:

```properties
# AuthHack backend check endpoint: <AuthHack website URL>/api/check
api_url=https://example.com/authhack/api/check
# One of the backend's AUTHHACK_API_TOKENS.
api_token=
```

Restart Velocity after editing it.

## Building

1. `./gradlew build`
2. Copy `build/libs/AuthHack-<version>.jar` into Velocity's `plugins/` folder

## Disclaimer

**This plugin is for educational and experimental purposes only**. Do not run this on a production server.
