package pl.plasmacode.anarchia;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

import static pl.plasmacode.anarchia.PlasmaCodeAnarchia.*;

/** Wszystkie GUI pluginu: panel eventowek, edycja regionu, sakiewka dropu, plecak Drakuli + blokady regionow. */
public class Gui implements Listener {

    public static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private static final Set<String> PVP_LIST = Set.of("lewe_jajko", "bombarda_maxima", "dynamit", "rozgotowana_kukurydza",
            "jajko_creepera", "balonik_z_helem", "blok_widmo", "wyrzutnia_hydro_klatki", "turbo_trap");

    public static class Holder implements InventoryHolder {
        public final String type;
        public int page = 1;
        public String region;
        private Inventory inv;

        public Holder(String type) { this.type = type; }

        @Override
        public Inventory getInventory() { return inv; }
    }

    private final PlasmaCodeAnarchia plugin;
    private final Map<UUID, Long> blockMsg = new HashMap<>();
    private final Map<UUID, Long> combat = new HashMap<>();

    public Gui(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
    }

    private ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        if (lore.length > 0) {
            List<net.kyori.adventure.text.Component> l = new ArrayList<>();
            for (String s : lore) l.add(c(s));
            meta.lore(l);
        }
        it.setItemMeta(meta);
        return it;
    }

    private Inventory create(Holder h, int size, String title) {
        Inventory inv = Bukkit.createInventory(h, size, c(title));
        h.inv = inv;
        return inv;
    }

    // ===================== PANEL EVENTOWEK =====================

    public void openPanel(Player p, int page) {
        List<ItemStack> all = plugin.items.all();
        int pages = Math.max(1, (int) Math.ceil(all.size() / 28.0));
        if (page < 1) page = 1;
        if (page > pages) page = pages;
        Holder h = new Holder("panel");
        h.page = page;
        Inventory inv = create(h, 54, "ᴀɴᴀʀᴄʜɪᴀ ɪᴛᴇᴍʏ | ᴘʟᴀsᴍᴀᴄᴏᴅᴇ &6🔥");
        int start = (page - 1) * 28;
        for (int i = 0; i < 28; i++) {
            int idx = start + i;
            if (idx < all.size()) inv.setItem(SLOTS[i], all.get(idx));
        }
        if (page > 1) inv.setItem(46, named(Material.ARROW, "&cPoprzednia strona", " &8» &cKliknij &4LEWYM&c, aby wrócić!"));
        if (page < pages) inv.setItem(52, named(Material.LIME_DYE, "&a&lNastępna strona!", " &8» &aKliknij &2LEWYM&a, aby przejść dalej!"));
        inv.setItem(49, named(Material.BARRIER, "&c&lZamknij", " &8» &7Kliknij &clewym&7, aby zamknąć!"));
        p.openInventory(inv);
    }

    // ===================== EDYCJA REGIONU =====================

    public void openRegionEdit(Player p, String name) {
        Data.Region r = plugin.data.regions.get(name);
        if (r == null) return;
        Holder h = new Holder("region");
        h.region = name;
        Inventory inv = create(h, 54, "&8Edycja regionu &7» &f" + name);
        ItemStack pane = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 54; i++) inv.setItem(i, pane);
        for (int s : SLOTS) inv.setItem(s, null);
        inv.setItem(4, named(Material.PAPER, "&a&lRegion &f" + name, " &8» &7Typ: &f" + r.type, "", " &8» &aKliknij przedmiot w swoim ekwipunku,",
                " &8» &aaby dodać go do blokady.", " &8» &cKliknij przedmiot tutaj, aby usunąć."));
        for (int i = 0; i < r.items.size() && i < 28; i++) inv.setItem(SLOTS[i], r.items.get(i));
        inv.setItem(49, named(Material.BARRIER, "&cZamknij!"));
        p.openInventory(inv);
    }

    // ===================== SAKIEWKA DROPU =====================

    public void openSack(Player p) {
        Holder h = new Holder("sack");
        Inventory inv = create(h, 54, "&8Sakiewka dropu");
        Map<Integer, ItemStack> sack = plugin.data.sacks.getOrDefault(p.getUniqueId(), new HashMap<>());
        for (int i = 0; i < 45; i++) if (sack.get(i) != null) inv.setItem(i, sack.get(i));
        inv.setItem(49, named(Material.BARRIER, "&cZamknij"));
        inv.setItem(50, named(Material.LIME_DYE, "&aWypłać wszystko", " &8» &7Kliknij, aby wypłacić wszystkie", " &8» &7przedmioty z sakiewki"));
        p.openInventory(inv);
    }

    private void give(Player p, ItemStack it) {
        Map<Integer, ItemStack> left = p.getInventory().addItem(it);
        for (ItemStack l : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), l);
    }

    // ===================== PLECAK DRAKULI =====================

    public void openBag(Player p) {
        Holder h = new Holder("bag");
        Inventory inv = Bukkit.createInventory(h, org.bukkit.event.inventory.InventoryType.HOPPER, c("&8Plecak Drakuli!"));
        h.inv = inv;
        List<ItemStack> bag = plugin.data.bags.getOrDefault(p.getUniqueId(), new ArrayList<>());
        for (int i = 0; i < bag.size() && i < 5; i++) inv.setItem(i, bag.get(i));
        p.openInventory(inv);
    }

    public void markCombat(Player p) {
        combat.put(p.getUniqueId(), System.currentTimeMillis());
    }

    public boolean inCombat(Player p) {
        Long t = combat.get(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t < 30000;
    }

    // ===================== KLIKNIECIA =====================

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        boolean top = e.getClickedInventory() != null && e.getClickedInventory().equals(e.getInventory());
        int slot = e.getSlot();
        ItemStack cur = e.getCurrentItem();
        switch (h.type) {
            case "panel" -> {
                if (!top) return;
                if (slot == 49) { p.closeInventory(); return; }
                if (slot == 52 && cur != null && cur.getType() == Material.LIME_DYE) { openPanel(p, h.page + 1); return; }
                if (slot == 46 && cur != null && cur.getType() == Material.ARROW) { openPanel(p, h.page - 1); return; }
                if (cur != null && cur.getType() != Material.AIR && Arrays.stream(SLOTS).anyMatch(s -> s == slot)) {
                    p.getInventory().addItem(cur.clone());
                    snd(p, Sound.ENTITY_ITEM_PICKUP);
                }
            }
            case "region" -> handleRegion(p, h, e, top, slot, cur);
            case "sack" -> {
                if (!top) return;
                Map<Integer, ItemStack> sack = plugin.data.sacks.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
                if (slot == 49) { p.closeInventory(); snd(p, Sound.UI_BUTTON_CLICK); }
                else if (slot == 50) {
                    for (int i = 0; i < 45; i++) {
                        ItemStack it = sack.remove(i);
                        if (it != null) give(p, it);
                    }
                    plugin.data.save();
                    title(p, "", "&aWypłacono wszystko...");
                    snd(p, Sound.ENTITY_ITEM_PICKUP);
                    openSack(p);
                } else if (slot < 45 && sack.get(slot) != null) {
                    give(p, sack.remove(slot));
                    plugin.data.save();
                    snd(p, Sound.ENTITY_ITEM_PICKUP);
                    title(p, "", "&aWypłacono przedmiot...");
                    openSack(p);
                }
            }
            case "bag" -> {
                List<ItemStack> bag = plugin.data.bags.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>());
                if (!top) {
                    if (cur == null || cur.getType() == Material.AIR) return;
                    if (inCombat(p)) { title(p, " ", "&cJesteś podczas &4walki&c!"); snd(p, Sound.ENTITY_VILLAGER_NO); return; }
                    if (bag.size() >= 5) { msg(p, "&cPlecak jest pełny (5 slotów)!"); snd(p, Sound.ENTITY_VILLAGER_NO); return; }
                    String id = plugin.items.idOf(cur);
                    if ("plecak_drakuli".equals(id)) return;
                    bag.add(cur.clone());
                    e.getClickedInventory().setItem(slot, null);
                    plugin.data.save();
                    snd(p, Sound.BLOCK_LEVER_CLICK);
                    openBag(p);
                    return;
                }
                if (slot >= 5 || slot >= bag.size()) return;
                ItemStack it = bag.get(slot);
                if (p.getInventory().firstEmpty() == -1) {
                    msg(p, "&cZwolnij miejsce w ekwipunku!");
                    snd(p, Sound.ENTITY_VILLAGER_NO);
                    p.closeInventory();
                    return;
                }
                p.getInventory().addItem(it);
                bag.remove(slot);
                plugin.data.save();
                snd(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP);
                openBag(p);
            }
            default -> { }
        }
    }

    private void handleRegion(Player p, Holder h, InventoryClickEvent e, boolean top, int slot, ItemStack cur) {
        Data.Region r = plugin.data.regions.get(h.region);
        if (r == null) { p.closeInventory(); return; }
        if (!top) {
            if (cur == null || cur.getType() == Material.AIR) return;
            String key = plugin.items.regionKey(cur);
            if (r.keys.contains(key)) { actionBar(p, "&cTen przedmiot jest już zablokowany!"); snd(p, Sound.ENTITY_VILLAGER_NO); return; }
            if (r.items.size() >= 28) { actionBar(p, "&cLimit 28 przedmiotów w regionie!"); snd(p, Sound.ENTITY_VILLAGER_NO); return; }
            ItemStack one = cur.clone();
            one.setAmount(1);
            r.items.add(one);
            r.keys.add(key);
            plugin.data.save();
            snd(p, Sound.ENTITY_ITEM_PICKUP);
            openRegionEdit(p, r.name);
            return;
        }
        if (slot == 49) { p.closeInventory(); return; }
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] == slot) {
                if (i < r.items.size()) {
                    r.items.remove(i);
                    if (i < r.keys.size()) r.keys.remove(i);
                    plugin.data.save();
                    snd(p, Sound.BLOCK_LEVER_CLICK);
                    openRegionEdit(p, r.name);
                }
                return;
            }
        }
    }

    // ===================== BLOKADY REGIONOW =====================

    /** true = przedmiot zablokowany w miejscu gracza (wysyla komunikat). */
    public boolean blocked(Player p, ItemStack it) {
        if (it == null || it.getType() == Material.AIR) return false;
        List<Data.Region> regs = plugin.data.regionsAt(p.getLocation());
        if (regs.isEmpty()) return false;
        String id = plugin.items.idOf(it);
        String key = plugin.items.regionKey(it);
        Data.Region hit = null;
        for (Data.Region r : regs) {
            boolean b = false;
            if (r.keys.contains(key)) b = true;
            else if (r.type.equals("spawn")) {
                if (id != null && !id.startsWith("anarchiczn") && !id.equals("korona_anarchii")) b = true;
            } else if (r.type.equals("pvp")) {
                if (id != null && PVP_LIST.contains(id)) b = true;
            }
            if (b) { hit = r; break; }
        }
        if (hit == null) return false;
        long now = System.currentTimeMillis();
        Long last = blockMsg.get(p.getUniqueId());
        if (last == null || now - last >= 1500) {
            blockMsg.put(p.getUniqueId(), now);
            String gdzie = hit.type.equals("spawn") ? "spawnie" : hit.type.equals("pvp") ? "strefie PvP" : "tym regionie";
            title(p, "&c&l✖ ZABLOKOWANE", "&7Tego przedmiotu nie użyjesz na &f" + gdzie + "&7!");
            msg(p, " &8» &c✖ &7Ten przedmiot jest &czablokowany &7w regionie &f" + hit.name + " &8(&7" + hit.type + "&8)&7!");
            snd(p, Sound.ENTITY_VILLAGER_NO);
        }
        return true;
    }

    /** true = gracz jest w regionie typu spawn (wysyla komunikat). */
    public boolean spawnDeny(Player p) {
        if (plugin.data.inType(p.getLocation(), "spawn")) {
            title(p, "", "&cNie możesz tego zrobić na spawnie!");
            snd(p, Sound.ENTITY_VILLAGER_NO);
            return true;
        }
        return false;
    }
}
