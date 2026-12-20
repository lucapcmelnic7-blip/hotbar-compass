package dev.defynex.purgatory.nullbook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LinkStorage {
   private static final Logger LOG = LoggerFactory.getLogger("nullbook");
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final List<Link> LINKS = new ArrayList<>();
   private static Path file;

   private LinkStorage() {
   }

   public static List<Link> links() {
      return LINKS;
   }

   public static void load(MinecraftServer server) {
      LINKS.clear();
      file = server.getSavePath(WorldSavePath.ROOT).resolve("nullbook_links.json");
      if (Files.exists(file)) {
         try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            List<Link> loaded = (List<Link>)GSON.fromJson(r, (new TypeToken<List<Link>>() {}).getType());
            if (loaded != null) {
               LINKS.addAll(loaded);
            }
         } catch (Exception e) {
            LOG.error("Could not read {}", file, e);
         }
      }
   }

   public static void save() {
      if (file != null) {
         try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            GSON.toJson(LINKS, w);
         } catch (Exception e) {
            LOG.error("Could not write {}", file, e);
         }
      }
   }

   public static void clear() {
      LINKS.clear();
      file = null;
   }
}
