package pl.plasmacode.anarchia;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.EulerAngle;
import org.bukkit.util.Vector;

import java.util.*;

import static pl.plasmacode.anarchia.PlasmaCodeAnarchia.*;

/** Zlozone mechaniki: jednorozec, cudowna latarnia, hydro klatka, pulapki, iluzja, serca, elytra, efekty pasywne. */
public class Special implements Listener {

    private final PlasmaCodeAnarchia plugin;
    private final List<BukkitTask> tasks = new ArrayList<>();

    public Special(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
    }

    // ===================== NARZEDZIA =====================

    public static Sound sound(String name) {
        if (name == null) return null;
        try {
            return Sound.valueOf(name.toUpperCase());
        } catch (Throwable t) {
            try {
                return Registry.SOUNDS.get(NamespacedKey.minecraft(name.toLowerCase().replace('_', '.')));
            } catch (Throwable t2) {
                return null;
            }
        }
    }

    public static PotionEffectType effect(String name) {
        if (name == null) return null;
        String n = name.toUpperCase();
        switch (n) {
            case "INCREASE_DAMAGE" -> n = "STRENGTH";
            case "DAMAGE_RESISTANCE" -> n = "RESISTANCE";
            case "SLOW" -> n = "SLOWNESS";
            case "FAST_DIGGING" -> n = "HASTE";
            case "SLOW_DIGGING" -> n = "MINING_FATIGUE";
            case "CONFUSION" -> n = "NAUSEA";
            case "JUMP" -> n = "JUMP_BOOST";
            default -> { }
        }
        PotionEffectType t = Registry.EFFECT.get(NamespacedKey.minecraft(n.toLowerCase()));
        if (t == null) t = PotionEffectType.getByName(name);
        return t;
    }

    private void cfgSound(Location at, ConfigurationSection s) {
        if (s == null || !s.getBoolean("enabled", true) || s.getString("sound") == null) return;
        Sound snd = sound(s.getString("sound"));
        if (snd != null) at.getWorld().playSound(at, snd, (float) s.getDouble("volume", 1.0), (float) s.getDouble("pitch", 1.0));
    }

    private void cfgMsg(Player p, ConfigurationSection root, String key, Map<String, String> repl) {
        if (p == null || !p.isOnline()) return;
        ConfigurationSection m = root.getConfigurationSection("messages." + key);
        if (m == null) return;
        String t = m.getString("title", "");
        String s = m.getString("subtitle", "");
        String ch = m.getString("chatMessage", "");
        for (Map.Entry<String, String> e : repl.entrySet()) {
            t = t.replace(e.getKey(), e.getValue());
            s = s.replace(e.getKey(), e.getValue());
            ch = ch.replace(e.getKey(), e.getValue());
        }
        if (!t.isEmpty() || !s.isEmpty()) title(p, t, s, 2);
        if (!ch.isEmpty()) msg(p, ch);
    }

    private static boolean isCmdBlock(Material m) {
        return m == Material.COMMAND_BLOCK || m == Material.CHAIN_COMMAND_BLOCK || m == Material.REPEATING_COMMAND_BLOCK
                || m == Material.STRUCTURE_BLOCK || m == Material.JIGSAW;
    }

    private static String key(Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    // ===================== ZADANIA OKRESOWE =====================

    public void startTasks() {
        // efekty pasywne (korona, kupa, lizak, roza) - co sekunde
        tasks.add(new BukkitRunnable() {
            @Override public void run() { passiveEffects(); }
        }.runTaskTimer(plugin, 20L, 20L));
        // lizak - skala 0.65
        tasks.add(new BukkitRunnable() {
            @Override public void run() { lizak(); }
        }.runTaskTimer(plugin, 10L, 10L));
        // wzmocniona elytra - ladowanie (co 15 ticków) i lądowanie (co 5)
        tasks.add(new BukkitRunnable() {
            @Override public void run() { elytraCharge(); }
        }.runTaskTimer(plugin, 15L, 15L));
        tasks.add(new BukkitRunnable() {
            @Override public void run() { elytraLand(); }
        }.runTaskTimer(plugin, 5L, 5L));
        // marchewka - actionbar
        tasks.add(new BukkitRunnable() {
            @Override public void run() { carrotBar(); }
        }.runTaskTimer(plugin, 20L, 20L));
    }

    public void shutdown() {
        for (BukkitTask t : tasks) t.cancel();
        tasks.clear();
        for (Unicorn u : new ArrayList<>(unicorns.values())) u.finish(null);
        for (Lantern l : new ArrayList<>(lanterns.values())) l.finish(false);
        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance sc = p.getAttribute(Attribute.SCALE);
            if (sc != null && (lizakOn.contains(p.getUniqueId()) || carrot.containsKey(p.getUniqueId()))) sc.setBaseValue(1.0);
            restoreHealth(p);
        }
        for (Runnable r : new ArrayList<>(cageRestorers)) r.run();
        cageRestorers.clear();
    }

    private final Set<UUID> lizakOn = new HashSet<>();
    private final Set<UUID> reachedEnd = new HashSet<>();

    private boolean holds(Player p, String id) {
        return id.equals(plugin.items.idOf(p.getInventory().getItemInMainHand()))
                || id.equals(plugin.items.idOf(p.getInventory().getItemInOffHand()));
    }

    private void applyEff(Player p, PotionEffectType t, int amp) {
        PotionEffect cur = p.getPotionEffect(t);
        if (cur != null && cur.getAmplifier() >= amp && cur.getDuration() > 20) return;
        p.addPotionEffect(new PotionEffect(t, 30, amp, true, false));
    }

    private void passiveEffects() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if ("korona_anarchii".equals(plugin.items.idOf(p.getInventory().getHelmet()))) {
                applyEff(p, PotionEffectType.STRENGTH, 1);
                applyEff(p, PotionEffectType.LUCK, 0);
                applyEff(p, PotionEffectType.RESISTANCE, 2);
                applyEff(p, PotionEffectType.SPEED, 1);
                applyEff(p, PotionEffectType.FIRE_RESISTANCE, 0);
            }
            if (holds(p, "kupa_anarchii")) applyEff(p, PotionEffectType.STRENGTH, 1);
            if (holds(p, "lizak")) applyEff(p, PotionEffectType.STRENGTH, 0);
            if (holds(p, "roza_kupidyna")) {
                applyEff(p, PotionEffectType.REGENERATION, 0);
                applyEff(p, PotionEffectType.RESISTANCE, 0);
            }
        }
    }

    private void lizak() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            AttributeInstance sc = p.getAttribute(Attribute.SCALE);
            if (sc == null) continue;
            boolean small = holds(p, "lizak");
            if (small && !lizakOn.contains(p.getUniqueId())) {
                lizakOn.add(p.getUniqueId());
                sc.setBaseValue(0.65);
            } else if (!small && lizakOn.remove(p.getUniqueId())) {
                sc.setBaseValue(1.0);
            }
        }
    }

    public void resetScale(Player p) {
        lizakOn.remove(p.getUniqueId());
        AttributeInstance sc = p.getAttribute(Attribute.SCALE);
        if (sc != null && !carrot.containsKey(p.getUniqueId())) sc.setBaseValue(1.0);
    }

    // ===================== WZMOCNIONA ELYTRA =====================

    private final Map<UUID, Double> elytra = new HashMap<>();
    private final Map<UUID, Location> elytraLast = new HashMap<>();
    private final Map<UUID, Long> elytraCd = new HashMap<>();

    private void elytraCharge() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (p.isGliding() && "wzmocniona_elytra".equals(plugin.items.idOf(p.getInventory().getChestplate()))) {
                Location last = elytraLast.get(id);
                if (last == null || !last.getWorld().equals(p.getWorld())) { elytraLast.put(id, p.getLocation()); continue; }
                double dist = last.distance(p.getLocation());
                double add = 0;
                if (dist >= 0.3 && dist <= 3) add = 0.33;
                else if (dist > 3 && dist <= 5) add = 1.13;
                else if (dist > 5 && dist <= 7) add = 2.66;
                else if (dist > 7) add = 4.33;
                double v = Math.min(100, elytra.getOrDefault(id, 0.0) + add);
                elytra.put(id, v);
                if (v >= 100) actionBar(p, "&bWzmocniona elytra &fzaładowana w &3100.00%");
                else actionBar(p, "&bWzmocniona elytra &fzaładowana w &3" + String.format(Locale.US, "%.2f", v) + "%");
                elytraLast.put(id, p.getLocation());
            } else {
                elytraLast.remove(id);
            }
        }
    }

    private void elytraLand() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            double v = elytra.getOrDefault(id, 0.0);
            if (v >= 0.01 && !p.isGliding() && p.isOnGround()) {
                if (v >= 100) {
                    explosionFx(p.getLocation(), true);
                    for (Entity e : p.getNearbyEntities(5, 5, 5)) {
                        if (e instanceof Player o && !o.equals(p)) reduceMaxHealth(o, "elytra", 20, 60, "&cWzmocniona elytra", "&7Straciłeś &c10 serc &7na &f60s");
                    }
                }
                elytra.put(id, 0.0);
            }
        }
    }

    public void elytraSneak(Player p) {
        UUID id = p.getUniqueId();
        if (elytra.getOrDefault(id, 0.0) < 0.01) return;
        long now = System.currentTimeMillis();
        Long last = elytraCd.get(id);
        if (last != null && now - last < 5000) return;
        elytraCd.put(id, now);
        elytra.put(id, 0.0);
        title(p, "", "&7Kliknąłeś &bSHIFT&7! Procenty elytry zostały wyczyszczone.");
        actionBar(p, "&bWzmocniona elytra &fzaładowana w &30.00%");
    }

    public void explosionFx(Location l, boolean huge) {
        l.getWorld().spawnParticle(huge ? Particle.EXPLOSION_EMITTER : Particle.EXPLOSION, l, 1);
        l.getWorld().playSound(l, Sound.ENTITY_GENERIC_EXPLODE, huge ? 1.5f : 1f, 1f);
    }

    // ===================== MAKSYMALNE ZDROWIE (serca) =====================

    private final Map<String, Double> reduced = new HashMap<>();

    public boolean reduceMaxHealth(Player p, String tag, double hp, int seconds, String t1, String t2) {
        String k = tag + ":" + p.getUniqueId();
        if (reduced.containsKey(k)) return false;
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a == null) return false;
        double rem = hp;
        if (rem > a.getBaseValue() - 2) rem = a.getBaseValue() - 2;
        if (rem <= 0) return false;
        reduced.put(k, rem);
        a.setBaseValue(a.getBaseValue() - rem);
        if (p.getHealth() > a.getBaseValue()) p.setHealth(a.getBaseValue());
        if (t1 != null) title(p, t1, t2, 3);
        new BukkitRunnable() {
            @Override public void run() {
                if (reduced.containsKey(k)) restoreOne(p, k);
            }
        }.runTaskLater(plugin, seconds * 20L);
        return true;
    }

    private void restoreOne(Player p, String k) {
        Double rem = reduced.remove(k);
        if (rem == null) return;
        AttributeInstance a = p.getAttribute(Attribute.MAX_HEALTH);
        if (a != null) a.setBaseValue(a.getBaseValue() + rem);
    }

    public void restoreHealth(Player p) {
        String suf = ":" + p.getUniqueId();
        for (String k : new ArrayList<>(reduced.keySet())) if (k.endsWith(suf)) restoreOne(p, k);
    }

    public boolean hasReduced(Player p, String tag) {
        return reduced.containsKey(tag + ":" + p.getUniqueId());
    }

    // ===================== SUPER NIESKONCZONA MARCHEWKA =====================

    private final Map<UUID, Long> carrot = new HashMap<>();

    public void useCarrot(Player p) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = carrot.get(id);
        if (last != null && now - last < 90000) {
            plugin.cooldownTitle(p, (long) Math.ceil((90000 - (now - last)) / 1000.0));
            return;
        }
        carrot.put(id, now);
        snd(p, Sound.ENTITY_GENERIC_EAT);
        title(p, "&6&lSuper nieskończona marchewka!", "&aAktywowana na 30 sekund!", 3);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 600, 2));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 600, 2));
        AttributeInstance sc = p.getAttribute(Attribute.SCALE);
        if (sc != null) sc.setBaseValue(2.5);
        new BukkitRunnable() {
            @Override public void run() {
                if (!p.isOnline()) return;
                AttributeInstance s = p.getAttribute(Attribute.SCALE);
                if (s != null) s.setBaseValue(1.0);
                title(p, "", "&cEfekt Super Marchewki wygasł!");
                snd(p, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.5f);
            }
        }.runTaskLater(plugin, 600L);
    }

    private void carrotBar() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Long last = carrot.get(p.getUniqueId());
            if (last == null) continue;
            long rem = 90000 - (now - last);
            if (rem <= 0) { carrot.remove(p.getUniqueId()); continue; }
            actionBar(p, "&6Super Nieskończona Marchewka &fza: &e" + (long) Math.ceil(rem / 1000.0) + "s");
        }
    }

    public void quit(Player p) {
        UUID id = p.getUniqueId();
        restoreHealth(p);
        AttributeInstance sc = p.getAttribute(Attribute.SCALE);
        if (sc != null && (carrot.containsKey(id) || lizakOn.contains(id))) sc.setBaseValue(1.0);
        lizakOn.remove(id);
        elytra.remove(id);
        elytraLast.remove(id);
        Unicorn u = unicorns.get(id);
        if (u != null) u.finish(null);
        stopIllusion(p, false);
        for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(plugin, p);
    }

    // ===================== ROG JEDNOROZCA =====================

    private final Map<UUID, Unicorn> unicorns = new HashMap<>();
    private final Map<UUID, Long> stunCd = new HashMap<>();

    public boolean isUnicorn(Entity e) {
        for (Unicorn u : unicorns.values()) if (u.horse.equals(e)) return true;
        return false;
    }

    private class Unicorn extends BukkitRunnable {
        final Player p;
        final Horse horse;
        final ConfigurationSection c;
        int ticks = 0;
        final int durationTicks;
        boolean done = false;

        Unicorn(Player p, Horse horse, ConfigurationSection c) {
            this.p = p;
            this.horse = horse;
            this.c = c;
            this.durationTicks = c.getInt("duration", 5) * 20;
        }

        @Override
        public void run() {
            ticks += 2;
            if (!p.isOnline()) { finish("offline"); return; }
            if (horse.isDead()) { finish("killed"); return; }
            if (ticks > 10 && !horse.getPassengers().contains(p)) { finish("dismounted"); return; }
            if (ticks >= durationTicks) { finish("expired"); return; }
            Location l = horse.getLocation();
            World w = l.getWorld();
            w.spawnParticle(Particle.HEART, l, 1, 0.6, 0.6, 0.6, 0.02);
            w.spawnParticle(Particle.END_ROD, l, 2, 0.6, 0.6, 0.6, 0.02);
            if (c.getBoolean("regions.destroyBlocks", true) && !noDestroy(l)) destroy(l);
            int stunSec = c.getInt("stun_duration", 3);
            for (Entity e : w.getNearbyEntities(l, 2.5, 2.5, 2.5)) {
                if (!(e instanceof Player v) || v.equals(p)) continue;
                if (plugin.data.inType(v.getLocation(), "spawn")) continue;
                long now = System.currentTimeMillis();
                Long last = stunCd.get(v.getUniqueId());
                if (last != null && now - last < 5000) continue;
                stunCd.put(v.getUniqueId(), now);
                v.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, stunSec * 20, 4));
                v.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 80, 0));
                v.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                cfgMsg(v, c, "stunned", Map.of());
                snd(v, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK);
                new BukkitRunnable() {
                    @Override public void run() { cfgMsg(v, c, "stun_ended", Map.of()); }
                }.runTaskLater(plugin, stunSec * 20L);
            }
        }

        boolean noDestroy(Location l) {
            if (plugin.data.inType(l, "spawn")) return true;
            List<String> names = c.getStringList("noDestroyRegions");
            if (!names.isEmpty()) for (Data.Region r : plugin.data.regionsAt(l)) if (names.contains(r.name)) return true;
            return false;
        }

        void destroy(Location l) {
            int R = 2;
            for (int x = -R; x <= R; x++) for (int y = -R; y <= R; y++) for (int z = -R; z <= R; z++) {
                if (x * x + y * y + z * z > R * R) continue;
                Block b = l.getWorld().getBlockAt(l.getBlockX() + x, l.getBlockY() + y, l.getBlockZ() + z);
                if (b.getY() < l.getBlockY()) continue;
                Material m = b.getType();
                if (m.isAir() || m == Material.BEDROCK || m == Material.BARRIER || isCmdBlock(m)) continue;
                if (cageBlocks.contains(key(b))) continue;
                b.setType(Material.AIR);
            }
        }

        void finish(String reason) {
            if (done) return;
            done = true;
            try { cancel(); } catch (IllegalStateException ignored) { }
            unicorns.remove(p.getUniqueId());
            if (!horse.isDead()) horse.remove();
            if (reason == null || reason.equals("offline")) return;
            cfgMsg(p, c, reason, Map.of());
            if (reason.equals("expired")) snd(p, Sound.ENTITY_HORSE_DEATH, 0.5f, 1f);
        }
    }

    public void useUnicorn(Player p) {
        ConfigurationSection c = plugin.rogCfg.getConfigurationSection("rogjednorozca");
        if (c == null) return;
        if (unicorns.containsKey(p.getUniqueId())) return;
        if (plugin.gui.spawnDeny(p)) return;
        List<String> aw = c.getStringList("regions.allowedWorlds");
        if (!aw.isEmpty() && !aw.contains(p.getWorld().getName())) {
            title(p, "", "&cNie możesz tego zrobić w tym świecie!");
            snd(p, Sound.ENTITY_VILLAGER_NO);
            return;
        }
        List<String> ar = c.getStringList("regions.allowedRegions");
        if (!ar.isEmpty()) {
            boolean ok = false;
            for (Data.Region r : plugin.data.regionsAt(p.getLocation())) if (ar.contains(r.name)) ok = true;
            if (!ok) {
                title(p, "", "&cNie możesz tego zrobić w tym miejscu!");
                snd(p, Sound.ENTITY_VILLAGER_NO);
                return;
            }
        }
        int cd = c.getInt("cooldown", 60);
        if (plugin.onCooldown(p, "rog", cd)) return;
        p.setCooldown(Material.GOAT_HORN, cd * 20);
        double speed = c.getDouble("horse_speed", 0.45);
        double hp = c.getDouble("horse_hearts", 4) * 2;
        Horse horse = p.getWorld().spawn(p.getLocation(), Horse.class, h -> {
            h.setAdult();
            h.setTamed(true);
            h.setOwner(p);
            h.setColor(Horse.Color.WHITE);
            h.setStyle(Horse.Style.NONE);
            h.setSilent(true);
            h.customName(c("&d&lJednorożec"));
            h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            AttributeInstance ms = h.getAttribute(Attribute.MOVEMENT_SPEED);
            if (ms != null) ms.setBaseValue(speed);
            AttributeInstance jp = h.getAttribute(Attribute.JUMP_STRENGTH);
            if (jp != null) jp.setBaseValue(0.9);
            AttributeInstance mh = h.getAttribute(Attribute.MAX_HEALTH);
            if (mh != null) mh.setBaseValue(hp);
            h.setHealth(Math.min(hp, mh != null ? mh.getValue() : hp));
        });
        horse.addPassenger(p);
        cfgSound(p.getLocation(), c.getConfigurationSection("sounds.use"));
        cfgSound(p.getLocation(), c.getConfigurationSection("sounds.success"));
        cfgMsg(p, c, "success", Map.of());
        Unicorn u = new Unicorn(p, horse, c);
        unicorns.put(p.getUniqueId(), u);
        u.runTaskTimer(plugin, 2L, 2L);
    }

    // ===================== CUDOWNA LATARNIA =====================

    private final Map<String, Lantern> lanterns = new HashMap<>();

    private static BossBar.Overlay overlay(String s) {
        return switch (s == null ? "" : s.toUpperCase()) {
            case "SEGMENTED_6" -> BossBar.Overlay.NOTCHED_6;
            case "SEGMENTED_10" -> BossBar.Overlay.NOTCHED_10;
            case "SEGMENTED_12" -> BossBar.Overlay.NOTCHED_12;
            case "SEGMENTED_20" -> BossBar.Overlay.NOTCHED_20;
            default -> BossBar.Overlay.PROGRESS;
        };
    }

    private static BossBar.Color barColor(String s) {
        try { return BossBar.Color.valueOf(s.toUpperCase()); } catch (Exception e) { return BossBar.Color.PURPLE; }
    }

    private class Lantern extends BukkitRunnable {
        final Player owner;
        final Block block;
        final Location center;
        final ConfigurationSection c;
        final int total;
        final int radius;
        int ticks = 0;
        final BossBar bar;
        final Set<UUID> viewers = new HashSet<>();
        final List<PotionEffectType> types = new ArrayList<>();
        final boolean barOn;
        final String titleTpl;
        boolean done = false;

        Lantern(Player owner, Block block, ConfigurationSection c) {
            this.owner = owner;
            this.block = block;
            this.c = c;
            this.center = block.getLocation().add(0.5, 0.5, 0.5);
            this.total = c.getInt("effect.duration", 30) * 20;
            this.radius = c.getInt("effect.radius", 30);
            this.barOn = c.getBoolean("bossbar.enabled", true);
            this.titleTpl = c.getString("bossbar.title", "&5Cudowna Latarnia &8(&d{TIME}s&8)");
            this.bar = BossBar.bossBar(c(fmt(total / 20)), 1f, barColor(c.getString("bossbar.color", "PURPLE")), overlay(c.getString("bossbar.style", "SEGMENTED_10")));
        }

        String fmt(int sec) {
            return titleTpl.replace("{TIME}", String.valueOf(sec)).replace("{PLAYER}", owner.getName());
        }

        @Override
        public void run() {
            ticks += 2;
            if (block.getType() != Material.BEACON) { finish(false); return; }
            if (ticks >= total) { finish(true); return; }
            float prog = Math.max(0f, Math.min(1f, 1f - (float) ticks / total));
            bar.progress(prog);
            if (ticks % 20 == 0 || ticks == 2) {
                bar.name(c(fmt((int) Math.ceil((total - ticks) / 20.0))));
                refreshViewers();
            }
            if (c.getBoolean("particles.enabled", true)) {
                if (ticks % 4 == 0) dust((float) c.getDouble("particles.ambient_dust_size", 0.8), 6);
                if (ticks % 4 == 0) center.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, center, 6, 1.0, 1.0, 1.0, 0.3);
            }
        }

        void dust(float size, int n) {
            Color col = Color.fromRGB(clamp(c.getInt("particles.dust_color_r", 255)), clamp(c.getInt("particles.dust_color_g", 150)), clamp(c.getInt("particles.dust_color_b", 200)));
            center.getWorld().spawnParticle(Particle.DUST, center, n, 0.7, 0.7, 0.7, 0, new Particle.DustOptions(col, size));
        }

        int clamp(int v) { return Math.max(0, Math.min(255, v)); }

        void refreshViewers() {
            if (!barOn) return;
            Set<UUID> now = new HashSet<>();
            for (Player p : center.getWorld().getPlayers()) {
                if (p.getLocation().distance(center) <= radius) {
                    now.add(p.getUniqueId());
                    if (viewers.add(p.getUniqueId())) {
                        p.showBossBar(bar);
                        cfgMsg(p, c, "enter", Map.of("{PLAYER}", owner.getName()));
                        cfgSound(p.getLocation(), c.getConfigurationSection("sounds.enter"));
                    }
                }
            }
            for (UUID id : new ArrayList<>(viewers)) {
                if (!now.contains(id)) {
                    viewers.remove(id);
                    Player p = Bukkit.getPlayer(id);
                    if (p != null) {
                        p.hideBossBar(bar);
                        cfgMsg(p, c, "exit", Map.of("{PLAYER}", owner.getName()));
                        cfgSound(p.getLocation(), c.getConfigurationSection("sounds.exit"));
                    }
                }
            }
        }

        void finish(boolean natural) {
            if (done) return;
            done = true;
            try { cancel(); } catch (IllegalStateException ignored) { }
            for (UUID id : viewers) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) p.hideBossBar(bar);
            }
            viewers.clear();
            lanterns.remove(key(block));
            if (block.getType() == Material.BEACON) block.setType(Material.AIR);
            for (PotionEffectType t : types) if (owner.isOnline()) owner.removePotionEffect(t);
            if (natural) {
                cfgSound(center, c.getConfigurationSection("sounds.ended"));
                center.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, center, 40, 1.0, 1.0, 1.0, 0.4);
                cfgMsg(owner, c, "ended", Map.of("{PLAYER}", owner.getName()));
            }
        }
    }

    public void useLantern(Player p, Block clicked) {
        ConfigurationSection c = plugin.latCfg.getConfigurationSection("cudownalatarnia");
        if (c == null) return;
        if (plugin.gui.spawnDeny(p)) return;
        Block target = clicked.getRelative(BlockFace.UP);
        if (!target.isEmpty() && !target.isReplaceable()) return;
        double minDist = Math.max(0, c.getDouble("placement.minDistance", 0));
        for (Lantern l : lanterns.values()) {
            if (l.block.getWorld().equals(target.getWorld()) && l.block.getLocation().distance(target.getLocation()) <= minDist) {
                cfgMsg(p, c, "overlap", Map.of("{PLAYER}", p.getName()));
                snd(p, Sound.ENTITY_VILLAGER_NO);
                return;
            }
        }
        int cd = c.getInt("cooldown", 120);
        if (plugin.onCooldown(p, "latarnia", cd)) return;
        p.setCooldown(Material.BEACON, cd * 20);
        target.setType(Material.BEACON);
        Lantern l = new Lantern(p, target, c);
        lanterns.put(key(target), l);
        for (Map<?, ?> m : c.getMapList("effects")) {
            PotionEffectType t = effect(String.valueOf(m.get("type")));
            if (t == null) continue;
            int dur = m.get("duration") instanceof Number n ? n.intValue() : 200;
            int amp = m.get("amplifier") instanceof Number n ? n.intValue() : 0;
            p.removePotionEffect(t);
            p.addPotionEffect(new PotionEffect(t, dur, amp));
            l.types.add(t);
        }
        ConfigurationSection sounds = c.getConfigurationSection("sounds");
        if (sounds != null && sounds.getBoolean("enabled", true)) cfgSound(p.getLocation(), sounds.getConfigurationSection("activation"));
        snd(p, Sound.ENTITY_PLAYER_LEVELUP, 2f, 0.8f);
        cfgMsg(p, c, "placed", Map.of("{PLAYER}", p.getName()));
        if (c.getBoolean("particles.enabled", true)) {
            for (int i = 0; i < 6; i++) l.dust(1.5f, 18);
            l.center.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, l.center, 40, 1.2, 1.2, 1.2, 0.35);
        }
        l.refreshViewers();
        l.runTaskTimer(plugin, 2L, 2L);
    }

    public boolean isLantern(Block b) {
        return lanterns.containsKey(key(b));
    }

    public void destroyLantern(Block b, Player breaker) {
        Lantern l = lanterns.get(key(b));
        if (l == null) return;
        ConfigurationSection c = l.c;
        cfgMsg(breaker, c, "destroyed", Map.of("{PLAYER}", breaker.getName()));
        cfgSound(l.center, c.getConfigurationSection("sounds.destroyed"));
        explosionFx(l.center, true);
        l.dust(1.5f, 30);
        l.finish(false);
    }

    // ===================== HYDRO KLATKA =====================

    private final Set<String> cageBlocks = new HashSet<>();
    private final List<Location> activeCages = new ArrayList<>();
    private final Map<String, Long> chunkCd = new HashMap<>();
    private final List<Runnable> cageRestorers = new ArrayList<>();

    private record Saved(Block b, BlockData data, boolean shell) { }

    public void hydroHit(Location impact, Player shooter) {
        World w = impact.getWorld();
        if (plugin.data.worldBlocked(w)) return;
        int cx = impact.getBlockX() >> 4, cz = impact.getBlockZ() >> 4;
        long now = System.currentTimeMillis();
        for (int x = cx; x <= cx + 1; x++) for (int z = cz; z <= cz + 1; z++) {
            Long t = chunkCd.get(w.getName() + ":" + x + ":" + z);
            if (t != null && (now - t) / 1000 < 430) {
                if (shooter != null) title(shooter, "", "&cPoczekaj jeszcze &e" + (430 - (now - t) / 1000) + "s &cna tym chunku!");
                return;
            }
        }
        for (int x = cx; x <= cx + 1; x++) for (int z = cz; z <= cz + 1; z++) chunkCd.put(w.getName() + ":" + x + ":" + z, now);
        Location center = new Location(w, impact.getBlockX() + 0.5, impact.getBlockY(), impact.getBlockZ() + 0.5);
        buildCage(center);
    }

    private void buildCage(Location center) {
        final int R = 9;
        World w = center.getWorld();
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        TreeMap<Integer, List<Saved>> layers = new TreeMap<>(Comparator.reverseOrder());
        List<Block> shellBlocks = new ArrayList<>();
        for (int x = -R - 1; x <= R + 1; x++) for (int y = -R - 1; y <= R + 1; y++) for (int z = -R - 1; z <= R + 1; z++) {
            double d = Math.sqrt(x * x + y * y + z * z);
            if (d > R + 0.5) continue;
            int by = cy + y;
            if (by < w.getMinHeight() || by >= w.getMaxHeight()) continue;
            Block b = w.getBlockAt(cx + x, by, cz + z);
            Material m = b.getType();
            if (d >= R - 0.5) {
                if (m == Material.BEDROCK) continue;
                if (plugin.data.inType(b.getLocation(), "spawn")) continue;
                if (b.getState(false) instanceof org.bukkit.block.TileState) continue;
                layers.computeIfAbsent(by, k -> new ArrayList<>()).add(new Saved(b, b.getBlockData(), true));
            } else if (!m.isAir()) {
                String n = m.name();
                if (n.contains("LOG") || n.contains("WOOD") || n.contains("LEAVES") || m == Material.GRASS_BLOCK || m == Material.STONE || m == Material.DIRT)
                    layers.computeIfAbsent(by, k -> new ArrayList<>()).add(new Saved(b, b.getBlockData(), false));
            }
        }
        activeCages.add(center);
        // bossbar
        BossBar bar = BossBar.bossBar(c("&bHydro Klatka"), 1f, BossBar.Color.BLUE, BossBar.Overlay.PROGRESS);
        Set<UUID> bv = new HashSet<>();
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                step++;
                bar.progress(Math.max(0f, 1f - step / 100f));
                if (step % 5 == 1) {
                    Set<UUID> now = new HashSet<>();
                    for (Player p : w.getPlayers()) if (p.getLocation().distance(center) <= R + 1) {
                        now.add(p.getUniqueId());
                        if (bv.add(p.getUniqueId())) p.showBossBar(bar);
                    }
                    for (UUID id : new ArrayList<>(bv)) if (!now.contains(id)) {
                        bv.remove(id);
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) p.hideBossBar(bar);
                    }
                }
                if (step >= 100) {
                    for (UUID id : bv) { Player p = Bukkit.getPlayer(id); if (p != null) p.hideBossBar(bar); }
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        List<Map.Entry<Integer, List<Saved>>> top = new ArrayList<>(layers.entrySet());
        Runnable restore = () -> {
            for (Saved s : (Iterable<Saved>) layers.values().stream().flatMap(List::stream)::iterator) {
                if (s.shell()) { cageBlocks.remove(key(s.b())); s.b().setBlockData(s.data(), false); }
                else {
                    Material cur = s.b().getType();
                    if (cur == Material.BUBBLE_CORAL_BLOCK || cur == Material.BLUE_TERRACOTTA || cur == Material.LIGHT_BLUE_TERRACOTTA)
                        s.b().setBlockData(s.data(), false);
                }
            }
            activeCages.remove(center);
        };
        cageRestorers.add(restore);
        // budowa od gory do dolu (co 2 ticki jedna warstwa)
        new BukkitRunnable() {
            int i = 0;
            @Override public void run() {
                if (i >= top.size()) {
                    cancel();
                    startRestore();
                    return;
                }
                for (Saved s : top.get(i).getValue()) {
                    Block b = s.b();
                    if (s.shell()) {
                        cageBlocks.add(key(b));
                        b.setType(Material.BLUE_GLAZED_TERRACOTTA, false);
                    } else {
                        String n = b.getType().name();
                        if (n.contains("LOG") || n.contains("WOOD")) b.setType(Material.BUBBLE_CORAL_BLOCK, false);
                        else if (n.contains("LEAVES")) b.setType(Material.BLUE_TERRACOTTA, false);
                        else b.setType(Material.LIGHT_BLUE_TERRACOTTA, false);
                    }
                }
                i++;
            }
            void startRestore() {
                new BukkitRunnable() {
                    @Override public void run() {
                        // odbudowa od dolu do gory
                        new BukkitRunnable() {
                            int k = top.size() - 1;
                            @Override public void run() {
                                if (k < 0) {
                                    activeCages.remove(center);
                                    cageRestorers.remove(restore);
                                    cancel();
                                    return;
                                }
                                for (Saved s : top.get(k).getValue()) {
                                    if (s.shell()) { cageBlocks.remove(key(s.b())); s.b().setBlockData(s.data(), false); }
                                    else {
                                        Material cur = s.b().getType();
                                        if (cur == Material.BUBBLE_CORAL_BLOCK || cur == Material.BLUE_TERRACOTTA || cur == Material.LIGHT_BLUE_TERRACOTTA)
                                            s.b().setBlockData(s.data(), false);
                                    }
                                }
                                k--;
                            }
                        }.runTaskTimer(plugin, 0L, 2L);
                    }
                }.runTaskLater(plugin, 150L);
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void cageBreak(BlockBreakEvent e) {
        if (cageBlocks.contains(key(e.getBlock()))) {
            e.setCancelled(true);
            title(e.getPlayer(), "", "&cNie możesz niszczyć granicy klatki!");
            e.getBlock().getWorld().playSound(e.getBlock().getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 1f);
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void cagePlace(BlockPlaceEvent e) {
        for (Location c : activeCages) {
            if (c.getWorld().equals(e.getPlayer().getWorld()) && c.distance(e.getPlayer().getLocation()) <= 9) {
                e.setCancelled(true);
                e.getBlock().getWorld().playSound(e.getBlock().getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 1f);
                title(e.getPlayer(), "", "&cNie możesz tutaj &4budować&c!");
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void cageTeleport(PlayerTeleportEvent e) {
        if (e.getCause() != PlayerTeleportEvent.TeleportCause.ENDER_PEARL && e.getCause() != PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT) return;
        for (Location c : activeCages) {
            if (c.getWorld().equals(e.getPlayer().getWorld()) && c.distance(e.getPlayer().getLocation()) <= 9) {
                e.setCancelled(true);
                title(e.getPlayer(), "", "&cNie możesz użyć perły kresu w podwodnej klatce!");
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void cageFade(BlockFadeEvent e) {
        if (e.getBlock().getType() == Material.BUBBLE_CORAL_BLOCK) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void cageExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> cageBlocks.contains(key(b)));
    }

    // ===================== PULAPKI / DOMEK =====================

    private void tset(Location base, int dx, int dy, int dz, Material m) {
        Block b = base.clone().add(dx, dy, dz).getBlock();
        if (b.getType() != Material.BEDROCK) b.setType(m);
    }

    private void tbanner(Location base, int dy, BlockFace face) {
        Block b = base.clone().add(0, dy, 0).getBlock();
        if (b.getType() == Material.BEDROCK) return;
        BlockData bd = Material.WHITE_BANNER.createBlockData();
        if (bd instanceof Rotatable r) r.setRotation(face);
        b.setBlockData(bd);
    }

    /** Turbo-Trap: pionowa pulapka z obsydianu. */
    public void buildTrap(Location l) {
        if (l.getBlock().getType() != Material.BEDROCK) l.getBlock().setType(Material.AIR);
        new BukkitRunnable() {
            int y = 3;
            @Override public void run() {
                if (y < -10) { cancel(); return; }
                if (y == 3) for (int x = -1; x <= 1; x++) tset(l, x, 3, 0, Material.OBSIDIAN);
                if (y == 2) tbanner(l, 2, BlockFace.SOUTH);
                if (y == 1) {
                    Block b = l.clone().add(0, 1, 0).getBlock();
                    if (b.getType() != Material.BEDROCK) {
                        BlockData bd = Material.OAK_TRAPDOOR.createBlockData();
                        if (bd instanceof TrapDoor td) { td.setFacing(BlockFace.EAST); td.setOpen(true); }
                        b.setBlockData(bd);
                    }
                }
                if (y == -1) tset(l, 0, -1, 0, Material.AIR);
                if (y >= -8 && y <= 2) { tset(l, 1, y, 0, Material.OBSIDIAN); tset(l, -1, y, 0, Material.OBSIDIAN); }
                if (y >= -6 && y <= 2) tset(l, 0, y, -1, Material.OBSIDIAN);
                if (y >= -6 && y <= -1) tset(l, 0, y, 1, Material.OBSIDIAN);
                if (y >= -9 && y <= -2) tbanner(l, y, y % 2 == 0 ? BlockFace.SOUTH_EAST : BlockFace.SOUTH_WEST);
                if (y >= -9 && y <= -7) {
                    for (int z = -1; z <= 1; z++) { tset(l, 1, y, z, Material.OBSIDIAN); tset(l, -1, y, z, Material.OBSIDIAN); }
                    tset(l, 0, y, 2, Material.OBSIDIAN);
                    tset(l, 0, y, -2, Material.OBSIDIAN);
                    if (y == -8 || y == -7) { tset(l, 0, y, 1, Material.OAK_FENCE); tset(l, 0, y, -1, Material.OAK_FENCE); }
                    if (y == -9) { tset(l, 0, -9, 1, Material.COBWEB); tset(l, 0, -9, -1, Material.COBWEB); }
                }
                if (y == -10) for (int z = -1; z <= 1; z++) tset(l, 0, -10, z, Material.OBSIDIAN);
                y--;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Turbo-Domek: drewniany domek 3x3. */
    public void buildHouse(Location l) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            tset(l, x, 0, z, Material.OAK_PLANKS);
            tset(l, x, 3, z, Material.OAK_PLANKS);
            if (x != 0 || z != 0) {
                if (x != 0 && z != 0) { tset(l, x, 1, z, Material.OAK_LOG); tset(l, x, 2, z, Material.OAK_LOG); }
                else { tset(l, x, 1, z, Material.OAK_PLANKS); tset(l, x, 2, z, Material.OAK_PLANKS); }
            }
        }
        tset(l, 0, 1, 0, Material.TORCH);
        l.getWorld().playSound(l, Sound.BLOCK_WOOD_PLACE, 1f, 1f);
    }

    // ===================== ROZDZKA ILUZJONISTY =====================

    private final Set<UUID> illusion = new HashSet<>();
    private final Map<UUID, ArmorStand> clones = new HashMap<>();

    public void illusion(Player p) {
        if (plugin.gui.spawnDeny(p)) return;
        if (plugin.onCooldown(p, "iluzja", 40)) return;
        UUID id = p.getUniqueId();
        illusion.add(id);
        title(p, "&5&lZniknięcie", "&7Jesteś &dniewidzialny&7! Uderzenie cię &cujawni&7.", 3);
        snd(p, Sound.ENTITY_ILLUSIONER_CAST_SPELL);
        for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p)) o.hidePlayer(plugin, p);
        p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 100, 0, true, false));
        Location loc = p.getLocation();
        Vector dir = loc.getDirection().setY(0);
        if (dir.lengthSquared() < 0.0001) dir = new Vector(0, 0, 1);
        final Vector d = dir.normalize();
        ArmorStand stand = loc.getWorld().spawn(loc, ArmorStand.class, a -> {
            a.setArms(true);
            a.setBasePlate(false);
            a.setInvulnerable(true);
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(p);
            head.setItemMeta(sm);
            a.getEquipment().setHelmet(head);
            a.getEquipment().setChestplate(p.getInventory().getChestplate());
            a.getEquipment().setLeggings(p.getInventory().getLeggings());
            a.getEquipment().setBoots(p.getInventory().getBoots());
            a.getEquipment().setItemInMainHand(p.getInventory().getItemInMainHand());
        });
        clones.put(id, stand);
        new BukkitRunnable() {
            int step = 0;
            @Override public void run() {
                if (step >= 34 || !illusion.contains(id) || stand.isDead()) {
                    stand.remove();
                    clones.remove(id);
                    cancel();
                    if (illusion.contains(id)) stopIllusion(p, true);
                    return;
                }
                step++;
                Vector v = d.clone().multiply(0.32);
                if (stand.isOnGround() && step % 6 == 0) v.setY(0.45); else v.setY(stand.getVelocity().getY());
                stand.setVelocity(v);
                double a = Math.toRadians(step % 2 == 0 ? 35 : -35);
                stand.setRightLegPose(new EulerAngle(a, 0, 0));
                stand.setLeftLegPose(new EulerAngle(-a, 0, 0));
                stand.setRightArmPose(new EulerAngle(-a, 0, 0));
                stand.setLeftArmPose(new EulerAngle(a, 0, 0));
            }
        }.runTaskTimer(plugin, 3L, 3L);
    }

    public boolean isIllusion(Player p) {
        return illusion.contains(p.getUniqueId());
    }

    public void stopIllusion(Player p, boolean msg) {
        if (!illusion.remove(p.getUniqueId())) return;
        ArmorStand a = clones.remove(p.getUniqueId());
        if (a != null) a.remove();
        for (Player o : Bukkit.getOnlinePlayers()) o.showPlayer(plugin, p);
        p.removePotionEffect(PotionEffectType.INVISIBILITY);
        if (msg) title(p, "", "&cZnowu jesteś widoczny!");
    }

    public void revealHit(Player p) {
        if (!illusion.contains(p.getUniqueId())) return;
        stopIllusion(p, false);
        title(p, "", "&cZostałeś &4ujawniony&c!");
    }
}
