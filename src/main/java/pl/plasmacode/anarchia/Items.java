package pl.plasmacode.anarchia;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.util.*;

public class Items {

    public static NamespacedKey KEY_ID;

    private final PlasmaCodeAnarchia plugin;
    private final Map<String, ItemStack> byId = new LinkedHashMap<>();
    private final Map<String, String> byName = new HashMap<>();
    private final List<String> order = new ArrayList<>();

    public Items(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
        KEY_ID = new NamespacedKey(plugin, "item_id");
        load();
    }

    private void load() {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "items.yml"));
        ConfigurationSection sec = y.getConfigurationSection("items");
        TreeMap<Integer, String> sorted = new TreeMap<>();
        Map<String, ItemStack> built = new HashMap<>();
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection s = sec.getConfigurationSection(id);
                if (s == null) continue;
                try {
                    built.put(id, build(id, s));
                    sorted.put(s.getInt("order"), id);
                } catch (Exception ex) {
                    plugin.getLogger().warning("Nie udalo sie zaladowac itemu " + id + ": " + ex.getMessage());
                }
            }
        }
        // Rog jednorozca (order 70) i Cudowna Latarnia (order 45) z osobnych plikow konfiguracyjnych
        ConfigurationSection rog = plugin.rogCfg.getConfigurationSection("rogjednorozca");
        if (rog != null) {
            built.put("rog_jednorozca", buildFromConfig("rog_jednorozca", rog));
            sorted.put(70, "rog_jednorozca");
        }
        ConfigurationSection lat = plugin.latCfg.getConfigurationSection("cudownalatarnia");
        if (lat != null) {
            built.put("cudowna_latarnia", buildFromConfig("cudowna_latarnia", lat));
            sorted.put(45, "cudowna_latarnia");
        }
        for (String id : sorted.values()) {
            ItemStack it = built.get(id);
            byId.put(id, it);
            order.add(id);
            byName.put(nameKey(it), id);
        }
    }

    private String nameKey(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        String n = (m != null && m.hasDisplayName()) ? PlasmaCodeAnarchia.plain(m.displayName()) : "";
        return it.getType().name() + "|" + n;
    }

    private void applyCommon(ItemMeta m, String id, int cmd) {
        m.getPersistentDataContainer().set(KEY_ID, PersistentDataType.STRING, id);
        if (cmd > 0) {
            CustomModelDataComponent comp = m.getCustomModelDataComponent();
            comp.setFloats(List.of((float) cmd));
            m.setCustomModelDataComponent(comp);
        }
    }

    private static List<Component> lore(List<String> l) {
        List<Component> out = new ArrayList<>();
        for (String s : l) out.add(PlasmaCodeAnarchia.c(s));
        return out;
    }

    private ItemStack build(String id, ConfigurationSection s) {
        Material mat = Material.valueOf(s.getString("material"));
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        if (s.getString("name") != null) m.displayName(PlasmaCodeAnarchia.c(s.getString("name")));
        List<String> lore = s.getStringList("lore");
        if (!lore.isEmpty()) m.lore(lore(lore));
        ConfigurationSection en = s.getConfigurationSection("enchants");
        if (en != null) {
            for (String k : en.getKeys(false)) {
                Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(k));
                if (e != null) m.addEnchant(e, en.getInt(k), true);
            }
        }
        if (s.getBoolean("hide")) m.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        if (s.getBoolean("unbreakable")) m.setUnbreakable(true);
        if (s.getString("texture") != null && m instanceof SkullMeta sm) {
            PlayerProfile prof = Bukkit.createProfile(UUID.randomUUID(), "Rubik");
            prof.setProperty(new ProfileProperty("textures", s.getString("texture")));
            sm.setPlayerProfile(prof);
        }
        applyCommon(m, id, s.getInt("cmd"));
        it.setItemMeta(m);
        return it;
    }

    private ItemStack buildFromConfig(String id, ConfigurationSection s) {
        Material mat = Material.valueOf(s.getString("material", "STONE").toUpperCase());
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.displayName(PlasmaCodeAnarchia.c(s.getString("name", id)));
        m.lore(lore(s.getStringList("lore")));
        if (s.getBoolean("glow")) m.setEnchantmentGlintOverride(true);
        for (String f : s.getStringList("flags")) {
            try { m.addItemFlags(ItemFlag.valueOf(f.toUpperCase())); } catch (IllegalArgumentException ignored) { }
        }
        applyCommon(m, id, s.getInt("customModelData", 0));
        it.setItemMeta(m);
        return it;
    }

    /** Wszystkie eventowki w kolejnosci z GUI. */
    public List<ItemStack> all() {
        List<ItemStack> l = new ArrayList<>();
        for (String id : order) l.add(byId.get(id).clone());
        return l;
    }

    public Set<String> ids() {
        return byId.keySet();
    }

    public ItemStack create(String id) {
        ItemStack i = byId.get(id);
        return i == null ? null : i.clone();
    }

    /** Zwraca id eventowki (z PDC lub po nazwie+materiale dla starych itemow ze skryptu) albo null. */
    public String idOf(ItemStack it) {
        if (it == null || it.getType() == Material.AIR || !it.hasItemMeta()) return null;
        ItemMeta m = it.getItemMeta();
        String id = m.getPersistentDataContainer().get(KEY_ID, PersistentDataType.STRING);
        if (id != null) return byId.containsKey(id) ? id : null;
        if (!m.hasDisplayName()) return null;
        return byName.get(nameKey(it));
    }

    /** Klucz regionu: id eventowki albo typ materialu. */
    public String regionKey(ItemStack it) {
        String id = idOf(it);
        return id != null ? "id:" + id : "t:" + it.getType().name();
    }

    public String displayName(String id) {
        ItemStack i = byId.get(id);
        return i == null ? id : PlasmaCodeAnarchia.plain(i.getItemMeta().displayName());
    }
}
