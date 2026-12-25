# Mythic tool Folia integration checks

Use an isolated disposable server. The test plugin exposes destructive `/mtprobe` fixtures to connected players and must never be installed on a public server.

The verified setup uses Folia 26.2 build 7, Java 25, SealCore, ExcellentEconomy 2.8.0-sealcore.2, nightcore 2.16.6, ViaVersion 5.13.2 and ViaBackwards 5.13.2. Via translates the installed Mineflayer client's 1.21.11 protocol. The server executes real 26.2 game mechanics. Bind the test server to `127.0.0.1`, port `25898`, with offline authentication and spawn protection disabled. Enable Shards and Economy and configure the money currency and default stone selling price of 1.

Build SealCore first. Set `TEST_SERVER` to the disposable server directory and run the following from the repository root. The classpath uses the dependencies already cached by Gradle.

```bash
./gradlew build
mkdir -p "$TEST_SERVER/probe-classes"
javac -proc:none --release 21 \
  -classpath "build/classes/java/main:$(find ~/.gradle/caches/modules-2/files-2.1 -name '*.jar' | paste -sd:)" \
  -d "$TEST_SERVER/probe-classes" docs/testing/mythic-tools/Probe.java
cp docs/testing/mythic-tools/paper-plugin.yml "$TEST_SERVER/probe-classes/"
jar cf "$TEST_SERVER/plugins/MythicToolProbe.jar" -C "$TEST_SERVER/probe-classes" .
```

Copy the current SealCore JAR into that server's plugins directory and start Folia. After it reports that startup is complete, run the following from the repository root. Install the existing test-bot npm dependencies first if needed.

```bash
node docs/testing/mythic-tools/client.cjs --auto
PROBE_PLAYER=RegionProbe node docs/testing/mythic-tools/client.cjs --auto --remote
```

Run the two clients concurrently for separate-region coverage. The second client teleports to x=2048.5. Each client checks the following through actual gameplay packets and delayed server assertions.

- Pickaxe and shovel planes, and oak foliage with an adjacent birch block preserved.
- Chest sale payment and use consumption.
- Main-hand and offhand water removal and remaining uses.
- Live tool transfer from chest through hopper to chest, plus removal of an expired tool.
- Mid-operation durability cutoff.
- Anvil opening while holding an exhausted tool, netherite repair, retained instance UUID, and restored area mining.
- XP-orb Mending from an exhausted state and restored area mining.

Each client must print `ALL CHECKS PASSED`. Also inspect the server log for exceptions and ownership failures. A fixed dig delay works around the installed client's enchantment decoding issue. The production server still validates the action. Interactive mode without `--auto` accepts JavaScript on stdin for additional probes.

These are integration checks against a running server. They supplement the pure JUnit tests and do not simulate every claim plugin or every possible region boundary arrangement.
