package pl.plasmacode.anarchia;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Trwale dane pluginu: regiony, sakiewki, plecaki, zablokowane swiaty, respawn totemu. */
public class Data {

    public static class Region {
        public String name;
        public String world;
        public String type;
        public int x1, x2, z1, z2;
        public List<String> keys = new ArrayList<>();
        public List<ItemStack> items = new ArrayList<>();

        public boolean contains(Location l) {
            if (l == null || l.getWorld() == null || !l.getWorld().getName().equals(world)) return false;
            return l.getX() >= x1 && l.getX() <= x2 + 1 && l.getZ() >= z1 && l.getZ() <= z2 + 1;
        }
    }

    private final PlasmaCodeAnarchia plugin;
    private final File file;
    public final Map<String, Region> regions = new LinkedHashMap<>();
    public final Set<String> blockedWorlds = new HashSet<>();
    public Location respawn;
    public final Map<UUID, Map<Integer, ItemStack>> sacks = new HashMap<>();
    public final Map<UUID, List<ItemStack>> bags = new HashMap<>();
    public final Map<UUID, Location> pos1 = new HashMap<>();
    public final Map<UUID, Location> pos2 = new HashMap<>();

    public Data(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        load();
    }

    public void load() {
        regions.clear();
        blockedWorlds.clear();
        sacks.clear();
        bags.clear();
        respawn = null;
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        blockedWorlds.addAll(y.getStringList("blockedWorlds"));
        respawn = y.getLocation("respawn");
        ConfigurationSection rs = y.getConfigurationSection("regions");
        if (rs != null) {
            for (String n : rs.getKeys(false)) {
                ConfigurationSection s = rs.getConfigurationSection(n);
                if (s == null) continue;
                Region r = new Region();
                r.name = n;
                r.world = s.getString("world");
                r.type = s.getString("type", "custom");
                r.x1 = s.getInt("x1");
                r.x2 = s.getInt("x2");
                r.z1 = s.getInt("z1");
                r.z2 = s.getInt("z2");
                r.keys = new ArrayList<>(s.getStringList("keys"));
                for (Object o : s.getList("items", new ArrayList<>())) if (o instanceof ItemStack is) r.items.add(is);
                regions.put(n, r);
            }
        }
        ConfigurationSection ss = y.getConfigurationSection("sacks");
        if (ss != null) {
            for (String u : ss.getKeys(false)) {
                Map<Integer, ItemStack> m = new HashMap<>();
                ConfigurationSection us = ss.getConfigurationSection(u);
                if (us == null) continue;
                for (String slot : us.getKeys(false)) {
                    ItemStack it = us.getItemStack(slot);
                    if (it != null) m.put(Integer.parseInt(slot), it);
                }
                sacks.put(UUID.fromString(u), m);
            }
        }
        ConfigurationSection bs = y.getConfigurationSection("bags");
        if (bs != null) {
            for (String u : bs.getKeys(false)) {
                List<ItemStack> l = new ArrayList<>();
                for (Object o : bs.getList(u, new ArrayList<>())) if (o instanceof ItemStack is) l.add(is);
                bags.put(UUID.fromString(u), l);
            }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("blockedWorlds", new ArrayList<>(blockedWorlds));
        y.set("respawn", respawn);
        for (Region r : regions.values()) {
            String p = "regions." + r.name + ".";
            y.set(p + "world", r.world);
            y.set(p + "type", r.type);
            y.set(p + "x1", r.x1);
            y.set(p + "x2", r.x2);
            y.set(p + "z1", r.z1);
            y.set(p + "z2", r.z2);
            y.set(p + "keys", r.keys);
            y.set(p + "items", r.items);
        }
        for (Map.Entry<UUID, Map<Integer, ItemStack>> e : sacks.entrySet()) {
            for (Map.Entry<Integer, ItemStack> s : e.getValue().entrySet())
                y.set("sacks." + e.getKey() + "." + s.getKey(), s.getValue());
        }
        for (Map.Entry<UUID, List<ItemStack>> e : bags.entrySet()) y.set("bags." + e.getKey(), e.getValue());
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Nie mozna zapisac data.yml: " + ex.getMessage());
        }
    }

    // ============ REGIONY ============

    public List<Region> regionsAt(Location l) {
        List<Region> out = new ArrayList<>();
        for (Region r : regions.values()) if (r.contains(l)) out.add(r);
        return out;
    }

    /** Czy lokacja lezy w regionie danego typu (spawn / pvp / custom). */
    public boolean inType(Location l, String type) {
        for (Region r : regions.values()) if (r.type.equals(type) && r.contains(l)) return true;
        return false;
    }

    public boolean worldBlocked(World w) {
        return blockedWorlds.contains(w.getName());
    }

    public Location respawnPoint() {
        if (respawn != null) return respawn;
        World w = Bukkit.getWorld("SPAWN01");
        if (w != null) return new Location(w, 0.5, 130, 0.5);
        return Bukkit.getWorlds().get(0).getSpawnLocation();
    }
}
