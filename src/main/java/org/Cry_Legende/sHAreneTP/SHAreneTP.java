package org.Cry_Legende.sHAreneTP;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

/**
 * Téléporte un joueur à un point au hasard de l'arène. /sharenetp est la racine d'administration ; /shatp (téléporter)
 * et /shatpadd (ajouter la position courante) restent des alias : le PNJ de l'arène lance « shatp <joueur> » en console.
 */
public class SHAreneTP extends JavaPlugin implements TabExecutor {

    private static final List<String> SUBCOMMANDS = List.of("tp", "add", "list", "remove", "reload");
    private static final int LIST_MAX_LINES = 50;

    private final List<Location> arenaLocations = new ArrayList<>();
    private final Random random = new Random();
    private volatile YamlConfiguration config = new YamlConfiguration();
    private volatile YamlConfiguration messages = new YamlConfiguration();
    // Faux si config.yml n'a pas pu être lu : add et remove refusent alors d'écrire, le fichier du serveur reste intact
    private boolean configReadable = true;

    @Override
    public void onEnable() {
        if (!new File(getDataFolder(), "config.yml").exists()) {
            saveDefaultConfig();
        }
        // Un fichier illisible n'est jamais réécrit : add et remove restent désactivés tant que config.yml l'est
        try {
            config = readConfig();
            loadLocations();
        } catch (ConfigException e) {
            configReadable = false;
            getLogger().severe("config.yml unreadable (" + e.getMessage() + "). Fix the file then run /sharenetp reload; add and remove are disabled until then.");
        }
        try {
            messages = readMessages();
        } catch (ConfigException e) {
            getLogger().severe("messages.yml unreadable (" + e.getMessage() + "). Jar texts used until the file is fixed.");
            messages = jarMessages();
        }
        if (getCommand("sharenetp") != null) {
            getCommand("sharenetp").setExecutor(this);
            getCommand("sharenetp").setTabCompleter(this);
        }
    }

    // ------------------------------------------------------------------ fichiers

    /** Fichier illisible : nom du fichier et erreur sur une seule ligne. */
    private static final class ConfigException extends Exception {
        final String file;

        ConfigException(String file, Exception cause) {
            super(summary(cause), cause);
            this.file = file;
        }

        private static String summary(Exception cause) {
            String text = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            text = text.replaceAll("[\\s&§]+", " ").strip();
            return text.length() > 200 ? text.substring(0, 200) + "..." : text;
        }
    }

    /** config.yml (tpSound et points d'arène), lu dans un objet à part. */
    private YamlConfiguration readConfig() throws ConfigException {
        File file = new File(getDataFolder(), "config.yml");
        YamlConfiguration loaded = new YamlConfiguration();
        try {
            loaded.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("config.yml", e);
        }
        return loaded;
    }

    private YamlConfiguration jarMessages() {
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(getResource("messages.yml")), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        } catch (IOException | RuntimeException e) {
            return new YamlConfiguration();
        }
    }

    /** messages.yml du serveur (créé depuis le jar s'il manque), complété par les valeurs du jar. */
    private YamlConfiguration readMessages() throws ConfigException {
        File file = new File(getDataFolder(), "messages.yml");
        if (!file.exists()) {
            saveResource("messages.yml", false);
        }
        YamlConfiguration loaded = new YamlConfiguration();
        try {
            loaded.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            throw new ConfigException("messages.yml", e);
        }
        loaded.setDefaults(jarMessages());
        return loaded;
    }

    private void apply(YamlConfiguration newConfig, YamlConfiguration newMessages) {
        config = newConfig;
        messages = newMessages;
        configReadable = true;
        loadLocations();
    }

    /** Points d'arène lus dans config.yml (section locations). Une entrée illisible est ignorée. */
    private void loadLocations() {
        List<Location> loaded = new ArrayList<>();
        ConfigurationSection section = config.getConfigurationSection("locations");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                if (section.get(key) instanceof Location loc) {
                    loaded.add(loc);
                }
            }
        }
        arenaLocations.clear();
        arenaLocations.addAll(loaded);
    }

    /** Réécrit toute la section locations (numérotation reprise à 0), puis config.yml. */
    private void saveLocations() throws IOException {
        YamlConfiguration current = config;
        current.set("locations", null);
        int index = 0;
        for (Location loc : arenaLocations) {
            current.set("locations." + index, loc);
            index++;
        }
        current.save(new File(getDataFolder(), "config.yml"));
    }

    // ------------------------------------------------------------------ messages

    private String message(String key, String... placeholders) {
        String text = messages.getString(key, key);
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            text = text.replace(placeholders[i], placeholders[i + 1]);
        }
        return ChatColor.translateAlternateColorCodes('&', text);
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
            rest = java.util.Arrays.copyOfRange(args, 1, args.length);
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
        Player target = Bukkit.getServer().getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(message("player-not-found", "%player%", args[0]));
            return;
        }
        Location tpLocation = arenaLocations.get(random.nextInt(arenaLocations.size()));
        target.teleport(tpLocation);
        Sound tpSound = sound(config.getString("tpSound", "ENTITY_ENDERMAN_TELEPORT"));
        if (tpSound != null) {
            target.playSound(tpLocation, tpSound, 1.0F, 1.0F);
        } else {
            getLogger().warning("Invalid 'tpSound' in config.yml: no sound played.");
        }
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
        arenaLocations.add(player.getLocation());
        try {
            saveLocations();
        } catch (IOException e) {
            arenaLocations.remove(arenaLocations.size() - 1);
            getLogger().warning("config.yml not written: " + e.getMessage());
            sender.sendMessage(message("write-error"));
            return;
        }
        sender.sendMessage(message("add-done", "%index%", String.valueOf(arenaLocations.size() - 1),
            "%total%", String.valueOf(arenaLocations.size())));
    }

    private void list(CommandSender sender) {
        if (arenaLocations.isEmpty()) {
            sender.sendMessage(message("list-empty"));
            return;
        }
        sender.sendMessage(message("list-header", "%total%", String.valueOf(arenaLocations.size())));
        for (int i = 0; i < arenaLocations.size() && i < LIST_MAX_LINES; i++) {
            Location loc = arenaLocations.get(i);
            World world = loc.getWorld();
            sender.sendMessage(message("list-line", "%index%", String.valueOf(i),
                "%world%", world == null ? "?" : world.getName(),
                "%x%", String.valueOf(loc.getBlockX()), "%y%", String.valueOf(loc.getBlockY()), "%z%", String.valueOf(loc.getBlockZ())));
        }
        if (arenaLocations.size() > LIST_MAX_LINES) {
            sender.sendMessage(message("list-more", "%count%", String.valueOf(arenaLocations.size() - LIST_MAX_LINES)));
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
        Location removed = arenaLocations.remove(index);
        try {
            saveLocations();
        } catch (IOException e) {
            arenaLocations.add(index, removed);
            getLogger().warning("config.yml not written: " + e.getMessage());
            sender.sendMessage(message("write-error"));
            return;
        }
        sender.sendMessage(message("remove-done", "%index%", String.valueOf(index), "%total%", String.valueOf(arenaLocations.size())));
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
            getLogger().warning("Reload cancelled, " + e.file + " unreadable: " + e.getMessage());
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

    /** Son lu en config : ancien nom (ENTITY_PLAYER_LEVELUP) ou clé (minecraft:entity.player.levelup). */
    static Sound sound(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim();
        if (s.indexOf(':') >= 0 || s.indexOf('.') >= 0) {
            NamespacedKey key = NamespacedKey.fromString(s.toLowerCase(Locale.ROOT));
            return key == null ? null : Registry.SOUND_EVENT.get(key);
        }
        try {
            return (Sound) Sound.class.getField(s.toUpperCase(Locale.ROOT)).get(null);
        } catch (ReflectiveOperationException | ClassCastException e) {
            return null;
        }
    }
}
