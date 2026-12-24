package org.Cry_Legende.sHAreneTP;

import org.Cry_Legende.socle.Couleurs;
import org.Cry_Legende.socle.FichierConfig;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.BoundingBox;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Téléporte un joueur à un point de l'arène, loin des combattants. /sharenetp est la racine d'administration ; /shatp (téléporter)
 * et /shatpadd (ajouter la position courante) restent des alias : le PNJ de l'arène lance « shatp <joueur> » en console.
 */
public class SHAreneTP extends JavaPlugin implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("tp", "add", "list", "remove", "reload");

    /** Remplacée en entier à chaque changement : une téléportation en cours garde la sienne. */
    private volatile List<Point> arenaLocations = List.of();
    private final Random random = new Random();
    /** Points bouchés déjà signalés depuis le dernier chargement : une ligne en console par point, pas une par arrivée. */
    private final Set<Location> reported = ConcurrentHashMap.newKeySet();
    private volatile YamlConfiguration config = new YamlConfiguration();
    private volatile YamlConfiguration messages = new YamlConfiguration();
    // Faux si config.yml n'a pas pu être lu : add et remove refusent alors d'écrire, le fichier du serveur reste intact
    private boolean configReadable = true;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        // Un fichier illisible n'est jamais réécrit : add et remove restent désactivés tant que config.yml l'est
        try {
            config = readConfig();
            loadLocations();
        } catch (ConfigException e) {
            configReadable = false;
            getLogger().severe("config.yml illisible (" + e.getMessage() + ") : corrigez-le puis faites /sharenetp reload. D'ici là, aucun point, et add et remove sont refusés.");
        }
        try {
            messages = readMessages();
        } catch (ConfigException e) {
            getLogger().severe("messages.yml illisible (" + e.getMessage() + ") : textes livrés avec le plugin en attendant.");
            messages = jarMessages();
        }
        getCommand("sharenetp").setExecutor(this);
        getCommand("sharenetp").setTabCompleter(this);
    }

    // ------------------------------------------------------------------ fichiers

    /** Fichier illisible : son nom, et la ligne et le problème en message. */
    private static final class ConfigException extends Exception {
        final String file;

        ConfigException(String file, Exception cause) {
            super(cause.getCause() instanceof InvalidConfigurationException detail ? detail.getMessage() : cause.getMessage(), cause);
            this.file = file;
        }
    }

    /**
     * config.yml (tpSound et points d'arène), lu dans un objet à part et complété par les options nouvelles du jar.
     * Les points sont des données : ceux d'exemple du jar ne sont jamais ajoutés au fichier, ni lus à la place d'une
     * section absente.
     */
    private YamlConfiguration readConfig() throws ConfigException {
        YamlConfiguration loaded;
        try {
            dropLocationTags();
            loaded = FichierConfig.charger(this, "config.yml", "locations");
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("config.yml", e);
        }
        loaded.setDefaults(new YamlConfiguration());
        return loaded;
    }

    /**
     * Points écrits par les premières versions : leur ligne {@code ==: org.bukkit.Location} fait chercher le monde à Bukkit dès la
     * lecture, et le point est perdu si ce monde n'est pas encore chargé. Elle est retirée du fichier une fois pour toutes.
     */
    private void dropLocationTags() throws IOException {
        Path file = getDataFolder().toPath().resolve("config.yml");
        String text;
        try {
            text = Files.exists(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        } catch (CharacterCodingException e) {
            return; // pas enregistré en UTF-8 : la lecture qui suit le dit avec le remède
        }
        String clean = withoutLocationTags(text);
        if (!clean.equals(text)) {
            Files.writeString(file, clean, StandardCharsets.UTF_8, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        }
    }

    static String withoutLocationTags(String text) {
        return text.replaceAll("(?m)^[ \\t]*==:[ \\t]*org\\.bukkit\\.Location[ \\t]*\\r?\\n", "");
    }

    private YamlConfiguration jarMessages() {
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(getResource("messages.yml")), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (IOException | RuntimeException e) {
            return new YamlConfiguration();
        }
    }

    /**
     * messages.yml du serveur (créé depuis le jar s'il manque), complété par les messages nouveaux du jar et par ses
     * valeurs.
     */
    private YamlConfiguration readMessages() throws ConfigException {
        try {
            return FichierConfig.charger(this, "messages.yml");
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("messages.yml", e);
        }
    }

    private void apply(YamlConfiguration newConfig, YamlConfiguration newMessages) {
        config = newConfig;
        messages = newMessages;
        configReadable = true;
        loadLocations();
    }

    /**
     * Point de l'arène : nom du monde et coordonnées, jamais un monde chargé. Le monde est cherché à l'usage, donc un monde
     * encore absent au démarrage (ou chargé après ce plugin, par SHWorlds ou un autre) ne fait perdre aucun point.
     */
    private record Point(String world, double x, double y, double z, float yaw, float pitch) {

        static Point of(Location location) {
            return new Point(location.getWorld() == null ? "" : location.getWorld().getName(),
                location.getX(), location.getY(), location.getZ(), location.getYaw(), location.getPitch());
        }

        /** Le point dans son monde, ou null si ce monde n'est pas chargé. */
        Location resolve() {
            World found = Bukkit.getWorld(world);
            return found == null ? null : new Location(found, x, y, z, yaw, pitch);
        }
    }

    /**
     * Points d'arène lus dans config.yml (section locations, un monde et des coordonnées par point). Une entrée illisible
     * est ignorée et dite dans la console.
     */
    private void loadLocations() {
        List<Point> loaded = new ArrayList<>();
        ConfigurationSection section = config.getConfigurationSection("locations");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                ConfigurationSection entry = section.getConfigurationSection(key);
                String world = entry == null ? null : entry.getString("world");
                if (world == null || world.isBlank() || !entry.isSet("x") || !entry.isSet("y") || !entry.isSet("z")) {
                    getLogger().warning("config.yml, locations." + key + " : world, x, y et z sont obligatoires, point laissé de côté.");
                    continue;
                }
                loaded.add(new Point(world, entry.getDouble("x"), entry.getDouble("y"), entry.getDouble("z"),
                    (float) entry.getDouble("yaw"), (float) entry.getDouble("pitch")));
            }
        }
        arenaLocations = List.copyOf(loaded);
        reported.clear();
    }

    /**
     * Remplace les points et réécrit la section locations (numérotation reprise à 0). config.yml est relu juste avant : une option
     * changée à la main depuis le dernier rechargement reste.
     *
     * @return faux si le fichier n'a pas pu être relu ou écrit (dit à l'expéditeur) : les points n'ont alors pas changé
     */
    private boolean saveLocations(CommandSender sender, List<Point> points) {
        YamlConfiguration current;
        try {
            current = readConfig();
        } catch (ConfigException e) {
            getLogger().warning("config.yml illisible, point non enregistré : " + e.getMessage());
            sender.sendMessage(message("config-unreadable"));
            return false;
        }
        current.set("locations", null);
        int index = 0;
        for (Point point : points) {
            String path = "locations." + index + ".";
            current.set(path + "world", point.world());
            current.set(path + "x", point.x());
            current.set(path + "y", point.y());
            current.set(path + "z", point.z());
            current.set(path + "yaw", (double) point.yaw());
            current.set(path + "pitch", (double) point.pitch());
            index++;
        }
        try {
            current.save(new File(getDataFolder(), "config.yml"));
        } catch (IOException e) {
            getLogger().log(Level.WARNING, "config.yml non écrit", e);
            sender.sendMessage(message("write-error"));
            return false;
        }
        config = current;
        arenaLocations = List.copyOf(points);
        return true;
    }

    // ------------------------------------------------------------------ messages

    private String message(String key, String... placeholders) {
        String text = messages.getString(key);
        if (text == null) {
            text = key;
        }
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            text = text.replace(placeholders[i], placeholders[i + 1]);
        }
        return Couleurs.codes(text);
    }

    private boolean can(CommandSender sender, String sub) {
        return sender.hasPermission("sharenetp.admin." + sub);
    }

    private List<String> allowed(CommandSender sender) {
        List<String> result = new ArrayList<>();
        for (String sub : SUBCOMMANDS) {
            if (can(sender, sub)) result.add(sub);
        }
        return result;
    }

    private void usage(CommandSender sender) {
        List<String> allowed = allowed(sender);
        sender.sendMessage(allowed.isEmpty()
            ? message("no-permission")
            : message("admin-usage", "%commands%", String.join("|", allowed)));
    }

    // ------------------------------------------------------------------ commandes

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String used = label.toLowerCase(Locale.ROOT);
        int colon = used.indexOf(':');
        if (colon >= 0) used = used.substring(colon + 1);

        String sub;
        String[] rest;
        String first = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (used.equals("shatpadd")) {
            // Ancienne commande : ajoute la position courante
            sub = "add";
            rest = new String[0];
        } else if (SUBCOMMANDS.contains(first)) {
            sub = first;
            rest = Arrays.copyOfRange(args, 1, args.length);
        } else if (used.equals("shatp") && args.length > 0) {
            // Ancienne commande, utilisée en console par le PNJ de l'arène : /shatp <joueur>
            sub = "tp";
            rest = args;
        } else {
            usage(sender);
            return true;
        }
        if (!can(sender, sub)) {
            sender.sendMessage(message("no-permission"));
            return true;
        }
        switch (sub) {
            case "tp" -> teleport(sender, rest);
            case "add" -> add(sender);
            case "list" -> list(sender);
            case "remove" -> remove(sender, rest);
            default -> reload(sender);
        }
        return true;
    }

    private void teleport(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(message("tp-usage"));
            return;
        }
        if (arenaLocations.isEmpty()) {
            sender.sendMessage(message("no-points"));
            return;
        }
        // Le pseudo entier : un début de pseudo enverrait quelqu'un d'autre dans l'arène
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            sender.sendMessage(message("player-not-found", "%player%", args[0]));
            return;
        }
        // Seuls les points dont le monde est chargé comptent : un monde absent ne bloque pas les autres
        List<Location> usable = new ArrayList<>(arenaLocations.size());
        for (Point point : arenaLocations) {
            Location location = point.resolve();
            if (location != null) {
                usable.add(location);
            }
        }
        if (usable.isEmpty()) {
            sender.sendMessage(message("no-world-loaded"));
            return;
        }
        arrive(sender, target, usable);
    }

    /** Choisit le point d'arrivée. Son morceau de monde, s'il n'est pas chargé, l'est hors du fil du jeu avant le départ. */
    private void arrive(CommandSender sender, Player target, List<Location> points) {
        Location point = points.get(Eloignement.choisir(distances(points, target), config.getInt("points-les-plus-eloignes", 3), random));
        if (point.isChunkLoaded()) {
            land(sender, target, point, points);
        } else {
            point.getWorld().getChunkAtAsync(point).whenComplete((chunk, error) ->
                target.getScheduler().run(this, task -> land(sender, target, point, points), null));
        }
    }

    /** Un point bouché depuis son enregistrement (décor, construction) est laissé pour un autre ; le dernier est pris quand même. */
    private void land(CommandSender sender, Player target, Location point, List<Location> points) {
        if (points.size() > 1 && !isFree(point)) {
            if (reported.add(point)) {
                getLogger().warning("Point d'arène " + point.getWorld().getName() + " " + point.getBlockX() + " " + point.getBlockY() + " "
                    + point.getBlockZ() + " bouché par un bloc, un autre est pris : à déplacer (/sharenetp list, remove, add).");
            }
            points.remove(point);
            arrive(sender, target, points);
            return;
        }
        // Un joueur assis sur sa tête ferait refuser le passage d'un monde à l'autre
        target.eject();
        if (!target.teleport(point)) {
            sender.sendMessage(message("tp-refused", "%player%", target.getName()));
            return;
        }
        String tpSoundText = config.getString("tpSound", "ENTITY_ENDERMAN_TELEPORT 0.3 1");
        Son tpSound = Son.lire(tpSoundText);
        if (tpSound != null) {
            tpSound.jouer(target);
        } else if (!Son.muet(tpSoundText)) {
            getLogger().warning("config.yml, tpSound : son inconnu « " + tpSoundText + " », aucun son joué.");
        }
    }

    /** Vrai si un joueur debout tient à ce point (un tapis ou une dalle sous ses pieds ne le gêne pas). */
    private static boolean isFree(Location point) {
        double x = point.getX();
        double y = point.getY();
        double z = point.getZ();
        return !point.getWorld().hasCollisionsIn(new BoundingBox(x - 0.29, y + 0.01, z - 0.29, x + 0.29, y + 1.79, z + 0.29));
    }

    /**
     * Pour chaque point, la distance au combattant le plus proche : un joueur vivant, en survie ou en aventure, hors
     * vanish, dans le monde du point. Sans combattant, la distance est infinie et le tirage redevient un pur hasard.
     */
    private static double[] distances(List<Location> points, Player arriving) {
        double[] distances = new double[points.size()];
        for (int i = 0; i < distances.length; i++) {
            Location point = points.get(i);
            double closest = Double.POSITIVE_INFINITY;
            for (Player player : point.getWorld().getPlayers()) {
                if (player.equals(arriving) || player.isDead() || !fighting(player)) {
                    continue;
                }
                Location at = player.getLocation();
                double dx = at.getX() - point.getX();
                double dy = at.getY() - point.getY();
                double dz = at.getZ() - point.getZ();
                closest = Math.min(closest, dx * dx + dy * dy + dz * dz);
            }
            distances[i] = closest;
        }
        return distances;
    }

    private static boolean fighting(Player player) {
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)
            && player.getMetadata("vanished").stream().noneMatch(value -> value.asBoolean());
    }

    private void add(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(message("players-only"));
            return;
        }
        if (!configReadable) {
            sender.sendMessage(message("config-unreadable"));
            return;
        }
        List<Point> points = new ArrayList<>(arenaLocations);
        points.add(Point.of(player.getLocation()));
        if (saveLocations(sender, points)) {
            sender.sendMessage(message("add-done", "%index%", String.valueOf(points.size() - 1), "%total%", String.valueOf(points.size())));
        }
    }

    private void list(CommandSender sender) {
        if (arenaLocations.isEmpty()) {
            sender.sendMessage(message("list-empty"));
            return;
        }
        sender.sendMessage(message("list-header", "%total%", String.valueOf(arenaLocations.size())));
        int maxLines = Math.max(1, config.getInt("list-max-lines", 50));
        for (int i = 0; i < arenaLocations.size() && i < maxLines; i++) {
            Point point = arenaLocations.get(i);
            sender.sendMessage(message("list-line", "%index%", String.valueOf(i),
                "%world%", Bukkit.getWorld(point.world()) == null ? point.world() + " " + message("list-unknown-world") : point.world(),
                "%x%", String.valueOf((int) Math.floor(point.x())), "%y%", String.valueOf((int) Math.floor(point.y())),
                "%z%", String.valueOf((int) Math.floor(point.z()))));
        }
        if (arenaLocations.size() > maxLines) {
            sender.sendMessage(message("list-more", "%count%", String.valueOf(arenaLocations.size() - maxLines)));
        }
    }

    private void remove(CommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(message("remove-usage"));
            return;
        }
        if (!configReadable) {
            sender.sendMessage(message("config-unreadable"));
            return;
        }
        int index;
        try {
            index = Integer.parseInt(args[0]);
        } catch (NumberFormatException e) {
            index = -1;
        }
        if (index < 0 || index >= arenaLocations.size()) {
            sender.sendMessage(message("remove-invalid", "%max%", String.valueOf(arenaLocations.size() - 1)));
            return;
        }
        List<Point> points = new ArrayList<>(arenaLocations);
        points.remove(index);
        if (saveLocations(sender, points)) {
            sender.sendMessage(message("remove-done", "%index%", String.valueOf(index), "%total%", String.valueOf(points.size())));
        }
    }

    /**
     * /sharenetp reload : relit config.yml (tpSound et points) et messages.yml, vérifiés avant d'être pris en compte :
     * si l'un est illisible, rien ne change.
     */
    private void reload(CommandSender sender) {
        YamlConfiguration newConfig;
        YamlConfiguration newMessages;
        try {
            newConfig = readConfig();
            newMessages = readMessages();
        } catch (ConfigException e) {
            getLogger().warning("Rechargement annulé, " + e.file + " illisible : " + e.getMessage());
            sender.sendMessage(message("reload-error", "%file%", e.file, "%error%", e.getMessage()));
            return;
        }
        apply(newConfig, newMessages);
        sender.sendMessage(message("reload-done", "%total%", String.valueOf(arenaLocations.size())));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 1) {
            String start = args[0].toLowerCase(Locale.ROOT);
            return allowed(sender).stream().filter(sub -> sub.startsWith(start)).toList();
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String start = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("tp") && can(sender, "tp")) {
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(start)).toList();
            }
            if (sub.equals("remove") && can(sender, "remove")) {
                List<String> indexes = new ArrayList<>();
                for (int i = 0; i < arenaLocations.size(); i++) {
                    indexes.add(String.valueOf(i));
                }
                return indexes.stream().filter(index -> index.startsWith(start)).toList();
            }
        }
        return List.of();
    }
}
