# Minos

A Fabric mod for the Hypixel SkyBlock Bazaar. It shows the best flips for your purse, tracks your orders, and tells you when to hold, relist or cancel.

This is the source of the mod. The website that works out the flips is not in this repository.

## Your Minecraft login

**Your Minecraft session token goes to Mojang only. Our site never receives it.**

The mod reads the token once ([here](src/main/java/dev/bazaarscout/hud/LeaderboardClient.java#L306)) and hands it to Mojang's own `joinServer` call ([here](src/main/java/dev/bazaarscout/hud/LeaderboardClient.java#L312)), the same call the game makes when you join a server. That lets our site ask Mojang "is this really that player?". The site gets your Minecraft name and a random one-time code, and gives the mod its own separate sign-in token in return. That token can't be used to access your Minecraft account.

You don't have to take our word for it:

- Search the code for `getAccessToken`. It appears once.
- A test, [TokenGuardTest.java](src/test/java/dev/bazaarscout/hud/logic/TokenGuardTest.java), fails the build if the token is read anywhere else, used for anything but `joinServer`, or if the mod names a web address other than minos.bz, Hypixel's API and Minecraft's skin server. A release is only built when it passes.
- Releases carry a build attestation that ties each jar to this code (see below).

## What it sends

| When | What |
|---|---|
| Playing SkyBlock | A check for whether the beta is closed. While it is, who you are |
| Flips page | Your purse, rounded, and who you are |
| Tracking orders | The items in your orders, to get market figures. Prices come straight from Hypixel |
| Opening the menu | Your name and player ID, to see whether your account is linked |
| Linking an account | The code you type |
| "Share stats to leaderboard" on | Profit, flip counts, coins spent and earned, hours on SkyBlock, your Hypixel rank |
| "Share orders online" on | Your Bazaar orders (item, side, price, amount, fill progress and estimates), the same hourly figures and rank |

Every request to our site also carries the mod's version. Both sharing switches start off. Linking your account turns them on, and you can turn them off again in Settings.

## What it does in game

It reads the Bazaar menus, Bazaar chat messages, the scoreboard (purse) and the player list (your rank).

With "Stop mistyped prices" on, it holds back your own confirm click on a buy order above instant buy or a sell offer below instant sell. Ctrl-click passes it through.

It does not click in menus, place or cancel orders, or send chat messages. The one command it runs is `/bz <item>`, when you click a flip ([here](src/main/java/dev/bazaarscout/hud/BazaarScoutScreen.java#L649)).

## Check your download

Download only from this repository's Releases. Releases are built by GitHub from this code. With the [GitHub CLI](https://cli.github.com):

```
gh attestation verify minos-VERSION.jar -R minosbz/minos
```

## Build it yourself

With Java 25:

```
bash gradlew build
```

That builds for Minecraft 26.3. For 26.2, add `-Pminecraft_version=26.2`. Jars appear in `build/libs/`.

## Licence

All rights reserved. You may read and build this code to check it, not reuse it. See [LICENSE](LICENSE).

Not affiliated with Hypixel, Mojang or Microsoft.
