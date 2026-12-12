#!/bin/sh
# Plain-Java tests for the parts of Deflink that don't need Minecraft: chess rules, the team host,
# and team-code connections through MQTT brokers.
# Needs a JDK and a Gson jar: GSON_JAR=/path/to/gson.jar ./run.sh
# The team-code test also needs two MQTT brokers on 127.0.0.1:1883 and :1884 (e.g. node + aedes);
# it is skipped unless LINK_TEST=1.
set -e
cd "$(dirname "$0")"
SRC=../src/main/java/dev/luca/deflink
OUT=$(mktemp -d)
NET="$SRC/net/CosmeticNet.java $SRC/net/HostServer.java $SRC/net/Outbox.java $SRC/net/Wire.java $SRC/net/Link.java $SRC/net/Mqtt.java $SRC/net/Pipe.java $SRC/util/SafeFiles.java"

echo "== chess"
javac -d "$OUT/chess" $(find stubs/chess -name '*.java') $SRC/team/Chess.java ChessTest.java
java -cp "$OUT/chess" dev.luca.deflink.team.ChessTest

echo "== team host"
javac -cp "$GSON_JAR" -d "$OUT/host" $(find stubs/host -name '*.java') $NET HostTest.java LinkTest.java CosmeticTest.java
java -cp "$OUT/host:$GSON_JAR" dev.luca.deflink.net.HostTest

if [ "$LINK_TEST" = "1" ]; then
  echo "== team code (brokers)"
  java -cp "$OUT/host:$GSON_JAR" dev.luca.deflink.net.LinkTest
  echo "== cosmetics (brokers)"
  java -Ddeflink.brokers=127.0.0.1:1883,127.0.0.1:1884 -cp "$OUT/host:$GSON_JAR" dev.luca.deflink.net.CosmeticTest
fi
