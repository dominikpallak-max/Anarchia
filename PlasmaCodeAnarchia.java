package pl.plasmacode.anarchia;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

public class PlasmaCodeAnarchia extends JavaPlugin {

    public static PlasmaCodeAnarchia I;
    public Items items;
    public Data data;
    public Gui gui;
    public Special special;
    public YamlConfiguration rogCfg;
    public YamlConfiguration latCfg;
    private final Map<String, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        I = this;
        saveResource("items.yml", false);
        loadAll();
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(special, this);
        getServer().getPluginManager().registerEvents(new ItemListener(this), this);
        AnarchiaCommand cmd = new AnarchiaCommand(this);
        getCommand("plasmacode-anarchia").setExecutor(cmd);
        getCommand("plasmacode-anarchia").setTabCompleter(cmd);
        special.startTasks();
        getLogger().info("PlasmaCodeAnarchia wlaczony - zaladowano " + items.all().size() + " eventowek.");
    }

    @Override
    public void onDisable() {
        if (special != null) special.shutdown();
        if (data != null) data.save();
    }

    /** (Prze)ladowuje configi, itemy i dane. */
    public void loadAll() {
        File dir = getDataFolder();
        rogCfg = YamlConfiguration.loadConfiguration(new File(dir, "items.yml"));
        latCfg = rogCfg;
        items = new Items(this);
        if (data == null) data = new Data(this); else data.load();
        if (gui == null) gui = new Gui(this);
        if (special == null) special = new Special(this);
    }

    // ===================== POMOCNICZE =====================

    public static Component c(String s) {
        if (s == null) return Component.empty();
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public static String plain(Component comp) {
        if (comp == null) return "";
        return PlainTextComponentSerializer.plainText().serialize(comp);
    }

    public static void msg(Player p, String s) {
        p.sendMessage(c(s));
    }

    public static void title(Player p, String title, String sub) {
        title(p, title, sub, 2);
    }

    public static void title(Player p, String title, String sub, int seconds) {
        p.showTitle(Title.title(c(title), c(sub), Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(seconds), Duration.ofMillis(300))));
    }

    public static void actionBar(Player p, String s) {
        p.sendActionBar(c(s));
    }

    public static void snd(Player p, Sound s, float vol, float pitch) {
        p.playSound(p.getLocation(), s, vol, pitch);
    }

    public static void snd(Player p, Sound s) {
        snd(p, s, 1f, 1f);
    }

    /** Sprawdza cooldown. true = nadal trwa (wysyla komunikat), false = mozna uzyc (ustawia nowy cooldown). */
    public boolean onCooldown(Player p, String key, int seconds) {
        long now = System.currentTimeMillis();
        String k = key + ":" + p.getUniqueId();
        Long last = cooldowns.get(k);
        if (last != null && now - last < seconds * 1000L) {
            long rem = (long) Math.ceil((seconds * 1000L - (now - last)) / 1000.0);
            cooldownTitle(p, rem);
            return true;
        }
        cooldowns.put(k, now);
        return false;
    }

    public void cooldownTitle(Player p, long sec) {
        if (sec < 1) sec = 1;
        long m = sec / 60;
        long r = sec - m * 60;
        String t = m > 0 ? m + "m " + r + "s" : sec + "s";
        title(p, "&c&lUmiejętność w odnowieniu", "&7Do użycia za: &e" + t, 2);
        snd(p, Sound.ENTITY_VILLAGER_NO);
    }

    public void clearCooldowns(Player p) {
        String suf = ":" + p.getUniqueId();
        cooldowns.keySet().removeIf(k -> k.endsWith(suf));
    }
}
