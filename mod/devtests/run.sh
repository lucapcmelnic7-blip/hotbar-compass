#!/bin/sh
# Plain-Java tests for the parts of Deflink that don't need Minecraft: chess rules and the team host.
# Needs a JDK and a Gson jar: GSON_JAR=/path/to/gson.jar ./run.sh
set -e
cd "$(dirname "$0")"
SRC=../src/main/java/dev/luca/deflink
OUT=$(mktemp -d)

echo "== chess"
javac -d "$OUT/chess" $(find stubs/chess -name '*.java') $SRC/team/Chess.java ChessTest.java
java -cp "$OUT/chess" dev.luca.deflink.team.ChessTest

echo "== team host"
javac -cp "$GSON_JAR" -d "$OUT/host" $(find stubs/host -name '*.java') $SRC/net/HostServer.java $SRC/net/Outbox.java $SRC/net/Wire.java $SRC/util/SafeFiles.java HostTest.java
java -cp "$OUT/host:$GSON_JAR" dev.luca.deflink.net.HostTest
