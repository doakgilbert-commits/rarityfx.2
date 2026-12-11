Rarity FX - Fabric 1.21.11 (client only, needs Fabric API)

Animation plays only when you PICK UP an item (inventory count goes up with no menu open,
and a dropped item of that type was within ~4 blocks).

Commands:
  /rarityfx test <0-4>   preview a tier (0 = dirt ... 4 = netherite)
  /rarityfx toggle       turn animations on/off
  /rarityfx sound        turn sounds on/off

Build: see GitHub Actions workflow, or run `gradle build` (JDK 21, Gradle 9.x).
Jar: build/libs/rarityfx-1.0.0.jar
