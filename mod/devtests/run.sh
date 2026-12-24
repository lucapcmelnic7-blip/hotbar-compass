#!/bin/bash
# Plain-Java tests for the parts of Deflink that don't need Minecraft: chess, the other games, the team connection
# (host, reconnecting, slow relays, updates), the direct PC-to-PC line and the video codec.
# Needs a JDK (21+) and a Gson jar: GSON_JAR=/path/to/gson.jar ./run.sh
set -e
cd "$(dirname "$0")"
SRC=../src/main/java/dev/luca/deflink
OUT=$(mktemp -d)
echo "== chess"
javac -cp "$GSON_JAR" -d "$OUT/chess" $(find stubs/chess -name '*.java') $SRC/team/Chess.java ChessTest.java
java -cp "$OUT/chess:$GSON_JAR" dev.luca.deflink.team.ChessTest
echo "== games"
javac -cp "$GSON_JAR" -d "$OUT/games" $SRC/team/games/{Engine,Checkers,Battleship,Poker,Doodle}.java GamesTest.java
java -cp "$OUT/games:$GSON_JAR" dev.luca.deflink.team.games.GamesTest
echo "== fight recap"
javac -cp "$GSON_JAR" -d "$OUT/fight" $SRC/pvp/{Fight,Highlights}.java FightCheck.java
java -cp "$OUT/fight:$GSON_JAR" dev.luca.deflink.pvp.FightCheck
echo "== team connection"
javac -cp "$GSON_JAR" -d "$OUT/net" $(find stubs/host -name '*.java') $SRC/net/{HostServer,ChatOps,Outbox,Wire,Link,Mqtt,Pipe,Relay,TeamClient,TeamDocs,Version,Ident,Direct}.java $SRC/util/SafeFiles.java TinyBroker.java TeamTest.java DirectTest.java
java -cp "$OUT/net:$GSON_JAR" dev.luca.deflink.net.TeamTest
java -cp "$OUT/net:$GSON_JAR" dev.luca.deflink.net.DirectTest
# video: javac -d /tmp/v $SRC/video/*.java VideoTest.java; java -Xmx3g -cp /tmp/v dev.luca.deflink.video.VideoTest picture.png 1280 720 1000 60
