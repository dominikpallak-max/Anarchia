package pl.plasmacode.anarchia;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

import static pl.plasmacode.anarchia.PlasmaCodeAnarchia.*;

public class AnarchiaCommand implements TabExecutor {

    private static final String PERM = "plasmacode.anarchiaitems.admin";
    private final PlasmaCodeAnarchia plugin;

    public AnarchiaCommand(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
    }

    private void help(CommandSender s) {
        s.sendMessage(c("&8» &fLista komend:"));
        for (String x : new String[]{"panel", "reload", "region", "setrespawn", "world <świat>", "zresetujsakwe <gracz>", "spawncreeper [gracz]"})
            s.sendMessage(c(" &8- &f/plasmacode-anarchia " + x));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] a) {
        if (!sender.hasPermission(PERM)) {
            sender.sendMessage(c("&e⚠ &cNie posiadasz permisji!"));
            return true;
        }
        if (a.length == 0) { help(sender); return true; }
        String sub = a[0].toLowerCase();
        Player p = sender instanceof Player pl ? pl : null;

        switch (sub) {
            case "panel" -> {
                if (p == null) { sender.sendMessage("Tylko dla graczy."); return true; }
                plugin.gui.openPanel(p, 1);
            }
            case "reload" -> {
                plugin.reloadConfig();
                plugin.loadAll();
                sender.sendMessage(c("&8» &aPrzeładowano &2konfiguracje&a!"));
                if (p != null) {
                    title(p, "&2&l✔", "&aPrzeładowano &2konfiguracje&a!");
                    snd(p, Sound.ENTITY_PLAYER_LEVELUP);
                }
            }
            case "setrespawn" -> {
                if (p == null) return true;
                plugin.data.respawn = p.getLocation();
                plugin.data.save();
                msg(p, "&8» &e⚠ &aPomyślnie ustawiono lokalizację po śmierci z &2ułaskawieńcem&a!");
                snd(p, Sound.ENTITY_PLAYER_LEVELUP);
            }
            case "world" -> {
                if (a.length < 2) { sender.sendMessage(c("&8» &e⚠ &7Poprawne użycie: &5/plasmacode-anarchia world <world>")); return true; }
                String w = a[1];
                if (plugin.data.blockedWorlds.remove(w)) sender.sendMessage(c("&8» &e⚠ &aŚwiat &2" + w + " &azostał odblokowany dla bombardy!"));
                else { plugin.data.blockedWorlds.add(w); sender.sendMessage(c("&8» &e⚠ &cŚwiat &4" + w + " &czostał zablokowany dla bombardy!")); }
                plugin.data.save();
            }
            case "zresetujsakwe" -> {
                if (a.length < 2) { sender.sendMessage(c("&cPoprawne użycie: /plasmacode-anarchia zresetujsakwe <nick>")); return true; }
                Player t = Bukkit.getPlayerExact(a[1]);
                if (t == null) { sender.sendMessage(c("&cGracz jest offline.")); return true; }
                plugin.data.sacks.remove(t.getUniqueId());
                plugin.data.save();
                sender.sendMessage(c("&aWyczyszczono sakiewkę gracza &f" + t.getName() + "&a."));
                t.sendMessage(c("&cTwoja sakiewka została wyczyszczona przez administratora."));
            }
            case "spawncreeper" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : p;
                if (t == null) { sender.sendMessage(c("&cPodaj gracza online.")); return true; }
                spawnCreeper(t.getLocation());
            }
            case "region" -> region(sender, p, a);
            default -> help(sender);
        }
        return true;
    }

    public static void spawnCreeper(Location l) {
        Creeper cr = l.getWorld().spawn(l, Creeper.class);
        cr.customName(c("&2Zainfekowany Creeper"));
        cr.setPowered(true);
    }

    private void region(CommandSender sender, Player p, String[] a) {
        if (p == null) { sender.sendMessage("Tylko dla graczy."); return; }
        if (a.length < 2) {
            msg(p, "&8» &fKomendy regionów:");
            for (String x : new String[]{"wand", "create <nazwa> <spawn/pvp/custom>", "edit <nazwa>", "delete <nazwa>", "list"})
                msg(p, " &8- &f/plasmacode-anarchia region " + x);
            return;
        }
        Data d = plugin.data;
        switch (a[1].toLowerCase()) {
            case "wand" -> {
                ItemStack w = new ItemStack(Material.STICK);
                ItemMeta m = w.getItemMeta();
                m.displayName(c("&6&lRóżdżka regionów"));
                m.lore(List.of(c(" &8» &7LPM &8- &fpozycja 1"), c(" &8» &7PPM &8- &fpozycja 2")));
                w.setItemMeta(m);
                p.getInventory().addItem(w);
                msg(p, "&8» &aOtrzymałeś &2różdżkę regionów&a!");
            }
            case "create" -> {
                if (a.length < 4) { msg(p, "&8» &cUżycie: &f/plasmacode-anarchia region create <nazwa> <spawn/pvp/custom>"); return; }
                String n = a[2].toLowerCase();
                String t = a[3].toLowerCase();
                if (!List.of("spawn", "pvp", "custom").contains(t)) { msg(p, "&8» &cTyp musi być jednym z: &fspawn&c, &fpvp&c, &fcustom&c!"); return; }
                if (d.regions.containsKey(n)) { msg(p, "&8» &cRegion o takiej nazwie już istnieje!"); return; }
                Location p1 = d.pos1.get(p.getUniqueId());
                Location p2 = d.pos2.get(p.getUniqueId());
                if (p1 == null || p2 == null) { msg(p, "&8» &cNajpierw zaznacz obszar różdżką! &7(/plasmacode-anarchia region wand)"); return; }
                if (!p1.getWorld().equals(p2.getWorld())) { msg(p, "&8» &cObie pozycje muszą być w tym samym świecie!"); return; }
                Data.Region r = new Data.Region();
                r.name = n;
                r.type = t;
                r.world = p1.getWorld().getName();
                r.x1 = Math.min(p1.getBlockX(), p2.getBlockX());
                r.x2 = Math.max(p1.getBlockX(), p2.getBlockX());
                r.z1 = Math.min(p1.getBlockZ(), p2.getBlockZ());
                r.z2 = Math.max(p1.getBlockZ(), p2.getBlockZ());
                d.regions.put(n, r);
                d.save();
                msg(p, "&8» &aStworzono region &2" + n + " &8(&f" + t + "&8)&a! &7Użyj &f/plasmacode-anarchia region edit " + n + " &7aby dodać blokowane przedmioty.");
                snd(p, Sound.ENTITY_PLAYER_LEVELUP);
            }
            case "edit" -> {
                if (a.length < 3) { msg(p, "&8» &cUżycie: &f/plasmacode-anarchia region edit <nazwa>"); return; }
                String n = a[2].toLowerCase();
                if (!d.regions.containsKey(n)) { msg(p, "&8» &cNie ma takiego regionu!"); return; }
                plugin.gui.openRegionEdit(p, n);
            }
            case "delete" -> {
                if (a.length < 3) { msg(p, "&8» &cUżycie: &f/plasmacode-anarchia region delete <nazwa>"); return; }
                String n = a[2].toLowerCase();
                if (d.regions.remove(n) == null) { msg(p, "&8» &cNie ma takiego regionu!"); return; }
                d.save();
                msg(p, "&8» &aUsunięto region &2" + n + "&a!");
            }
            case "list" -> {
                if (d.regions.isEmpty()) { msg(p, "&8» &7Nie ma żadnych regionów."); return; }
                msg(p, "&8» &fRegiony:");
                for (Data.Region r : d.regions.values()) msg(p, " &8- &f" + r.name + " &8(&7" + r.type + "&8)");
            }
            default -> msg(p, "&8» &cNieznana komenda regionów.");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(List.of("panel", "reload", "region", "setrespawn", "world", "zresetujsakwe", "spawncreeper"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("region")) out.addAll(List.of("wand", "create", "edit", "delete", "list"));
        else if (a.length == 2 && a[0].equalsIgnoreCase("world")) for (World w : Bukkit.getWorlds()) out.add(w.getName());
        else if (a.length == 3 && a[0].equalsIgnoreCase("region") && List.of("edit", "delete").contains(a[1].toLowerCase())) out.addAll(plugin.data.regions.keySet());
        else if (a.length == 4 && a[0].equalsIgnoreCase("region") && a[1].equalsIgnoreCase("create")) out.addAll(List.of("spawn", "pvp", "custom"));
        else if (a.length == 2 && List.of("zresetujsakwe", "spawncreeper").contains(a[0].toLowerCase())) for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}
