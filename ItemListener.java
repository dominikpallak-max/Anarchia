package pl.plasmacode.anarchia;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static pl.plasmacode.anarchia.PlasmaCodeAnarchia.*;

/** Logika wszystkich eventowek (poza jednorozcem i latarnia - te sa w Special). */
public class ItemListener implements Listener {

    private final PlasmaCodeAnarchia plugin;
    private final Items items;
    private final Random rnd = new Random();
    private final NamespacedKey SRC;
    private final NamespacedKey TAG;

    private final Map<UUID, Long> lastAttackTime = new HashMap<>();
    private final Map<UUID, UUID> lastAttacker = new HashMap<>();
    private final Set<UUID> noJump = new HashSet<>();
    private final Set<UUID> frozen = new HashSet<>();
    private final Set<UUID> invulnerable = new HashSet<>();
    private final Map<UUID, Long> surferClick = new HashMap<>();
    private final Map<UUID, Integer> nielotaVer = new HashMap<>();
    private final Set<UUID> nielota = new HashSet<>();
    private final Map<UUID, BossBar> nielotaBar = new HashMap<>();
    private final Map<UUID, Snowman> olafs = new HashMap<>();
    private final Map<UUID, Integer> olafHits = new HashMap<>();
    private final Map<UUID, Long> olafCd = new HashMap<>();
    private final Map<UUID, Long> widmo = new HashMap<>();
    private final Map<UUID, Integer> arcusStage = new HashMap<>();
    private final Map<UUID, Long> arcusLast = new HashMap<>();
    private final Map<UUID, BossBar> arcusBar = new HashMap<>();
    private final Map<UUID, org.bukkit.scheduler.BukkitTask> arcusTask = new HashMap<>();
    private final Map<UUID, List<ItemStack>> bagSave = new HashMap<>();

    public ItemListener(PlasmaCodeAnarchia plugin) {
        this.plugin = plugin;
        this.items = plugin.items;
        this.SRC = new NamespacedKey(plugin, "src");
        this.TAG = new NamespacedKey(plugin, "tag");
    }

    // ===================== POMOCNICZE =====================

    private Items it() { return plugin.items; }

    private String main(Player p) { return plugin.items.idOf(p.getInventory().getItemInMainHand()); }

    private boolean spawn(Player p) { return plugin.gui.spawnDeny(p); }

    private boolean cd(Player p, String key, int sec) { return plugin.onCooldown(p, key, sec); }

    private void consume(Player p) {
        ItemStack i = p.getInventory().getItemInMainHand();
        if (i.getAmount() <= 1) p.getInventory().setItemInMainHand(null);
        else i.setAmount(i.getAmount() - 1);
    }

    private void effect(LivingEntity e, PotionEffectType t, int ticks, int amp) {
        e.addPotionEffect(new PotionEffect(t, ticks, amp));
    }

    private void tag(Entity e, String id) { e.getPersistentDataContainer().set(SRC, PersistentDataType.STRING, id); }

    private String src(Entity e) { return e.getPersistentDataContainer().get(SRC, PersistentDataType.STRING); }

    private void trueDamage(LivingEntity e, double hearts) {
        double hp = e.getHealth() - hearts * 2;
        if (hp <= 0) e.setHealth(0); else e.setHealth(hp);
    }

    private void giveBack(Player p, ItemStack i) {
        for (ItemStack l : p.getInventory().addItem(i).values()) p.getWorld().dropItemNaturally(p.getLocation(), l);
    }

    private boolean region(Location l) { return plugin.data.inType(l, "spawn"); }

    // ===================== BLOKADY REGIONOW (najpierw!) =====================

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() == Action.PHYSICAL) return;
        if (plugin.gui.blocked(e.getPlayer(), e.getPlayer().getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockDamage(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && plugin.gui.blocked(p, p.getInventory().getItemInMainHand())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockShoot(EntityShootBowEvent e) {
        if (e.getEntity() instanceof Player p && plugin.gui.blocked(p, e.getBow())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockPlace(BlockPlaceEvent e) {
        if (plugin.gui.blocked(e.getPlayer(), e.getItemInHand())) { e.setCancelled(true); return; }
        String id = it().idOf(e.getItemInHand());
        if (id != null && Set.of("zatruty_olowek", "structure", "blok_widmo", "dynamit", "cudowna_latarnia", "turbo_trap").contains(id)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void blockConsume(PlayerItemConsumeEvent e) {
        if (plugin.gui.blocked(e.getPlayer(), e.getItem())) e.setCancelled(true);
    }

    // ===================== RÓŻDŻKA REGIONÓW =====================

    @EventHandler
    public void wand(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getClickedBlock() == null) return;
        Player p = e.getPlayer();
        ItemStack t = p.getInventory().getItemInMainHand();
        if (t.getType() != Material.STICK || !t.hasItemMeta() || !t.getItemMeta().hasDisplayName()) return;
        if (!plain(t.getItemMeta().displayName()).equals("Różdżka regionów")) return;
        if (!p.hasPermission("plasmacode.anarchiaitems.admin")) return;
        Block b = e.getClickedBlock();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
            plugin.data.pos1.put(p.getUniqueId(), b.getLocation());
            actionBar(p, "&aPozycja 1 &7ustawiona &8(&f" + b.getX() + "&8, &f" + b.getY() + "&8, &f" + b.getZ() + "&8)");
            snd(p, Sound.BLOCK_LEVER_CLICK);
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            plugin.data.pos2.put(p.getUniqueId(), b.getLocation());
            actionBar(p, "&aPozycja 2 &7ustawiona &8(&f" + b.getX() + "&8, &f" + b.getY() + "&8, &f" + b.getZ() + "&8)");
            snd(p, Sound.BLOCK_LEVER_CLICK);
        }
    }

    // ===================== PRAWY / LEWY KLIK =====================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void interact(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        boolean right = a == Action.RIGHT_CLICK_AIR || a == Action.RIGHT_CLICK_BLOCK;
        boolean left = a == Action.LEFT_CLICK_AIR || a == Action.LEFT_CLICK_BLOCK;
        if (!right && !left) return;
        Player p = e.getPlayer();
        String id = main(p);
        if (id == null) return;

        // rozdzka iluzjonisty - LPM i PPM
        if (id.equals("rozdzka_iluzjonisty")) { e.setCancelled(true); plugin.special.illusion(p); return; }
        if (!right) return;

        switch (id) {
            case "krew_wampira" -> {
                e.setCancelled(true);
                AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
                p.setHealth(mh != null ? mh.getValue() : 20);
                consume(p);
                title(p, "&cKrew Wampira", "&fZostałeś &auleczony", 3);
            }
            case "parawan" -> {
                e.setCancelled(true);
                if (spawn(p)) return;
                consume(p);
                plugin.special.explosionFx(p.getLocation(), false);
                title(p, "&eParawan", "&7Odepchnąłeś pobliskich &fgraczy", 3);
                for (Entity en : p.getNearbyEntities(7, 7, 7)) {
                    if (!(en instanceof Player o) || o.equals(p)) continue;
                    title(o, "&e", "&f" + p.getName() + "&7 strzelił ciebie &eparawanem&7!", 4);
                    Vector back = o.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (back.lengthSquared() > 0) back.normalize().multiply(1.5);
                    back.setY(0.5);
                    o.setVelocity(back);
                    o.removePotionEffect(PotionEffectType.SLOWNESS);
                    o.removePotionEffect(PotionEffectType.BLINDNESS);
                    effect(o, PotionEffectType.SLOWNESS, 200, 3);
                    effect(o, PotionEffectType.BLINDNESS, 100, 0);
                    snd(o, Sound.ENTITY_GENERIC_EXPLODE);
                    snd(p, Sound.ENTITY_GENERIC_EXPLODE);
                }
            }
            case "rozgotowana_kukurydza" -> {
                e.setCancelled(true);
                if (spawn(p)) return;
                if (cd(p, "kuku", 90)) return;
                DragonFireball f = p.launchProjectile(DragonFireball.class, p.getLocation().getDirection().multiply(0.6));
                tag(f, "kukurydza");
            }
            case "boski_topor" -> {
                if (spawn(p)) return;
                if (cd(p, "boski", 60)) return;
                UUID u = p.getUniqueId();
                invulnerable.add(u);
                snd(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 2f, 0.5f);
                snd(p, Sound.ENTITY_GENERIC_EXPLODE);
                title(p, "", "&bAktywowałeś boski topór&7!");
                plugin.special.explosionFx(p.getLocation(), true);
                effect(p, PotionEffectType.GLOWING, 60, 0);
                for (Entity en : p.getNearbyEntities(7, 7, 7)) {
                    if (!(en instanceof Player o) || o.equals(p)) continue;
                    title(o, "", "&b" + p.getName() + " &7aktywował &bboski topór&7!");
                    snd(o, Sound.ENTITY_ENDER_DRAGON_GROWL, 2f, 0.5f);
                    Vector back = o.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (back.lengthSquared() > 0) back.normalize().multiply(1.5);
                    back.setY(0.5);
                    o.setVelocity(back);
                }
                Bukkit.getScheduler().runTaskLater(plugin, () -> invulnerable.remove(u), 60L);
            }
            case "dynamit" -> {
                e.setCancelled(true);
                Block b = e.getClickedBlock();
                if (b == null || b.getType() != Material.BEDROCK || b.getY() <= -62) return;
                if (spawn(p)) return;
                if (plugin.data.worldBlocked(p.getWorld())) return;
                b.setType(Material.AIR);
                consume(p);
                title(p, "", "&aZniszczono skałę!");
                snd(p, Sound.ENTITY_GENERIC_EXPLODE);
            }
            case "bombarda_maxima" -> {
                e.setCancelled(true);
                if (plugin.data.worldBlocked(p.getWorld())) return;
                if (spawn(p)) return;
                Location sp = plugin.data.respawn;
                if (sp != null && sp.getWorld().equals(p.getWorld())) {
                    double d = sp.distance(p.getLocation());
                    if (d < 130) {
                        title(p, "", "&cMusisz być dalej od spawna! &8(&e" + (130 - (int) Math.floor(d)) + " kratek!&c&8)");
                        snd(p, Sound.ENTITY_VILLAGER_NO);
                        return;
                    }
                }
                consume(p);
                Fireball f = p.launchProjectile(Fireball.class, p.getLocation().getDirection().multiply(0.6));
                f.setYield(0f);
                f.setIsIncendiary(false);
                tag(f, "bombarda");
            }
            case "wedka_surferka" -> {
                long now = System.currentTimeMillis();
                Long last = surferClick.get(p.getUniqueId());
                if (last != null && now - last < 1000) {
                    if (cd(p, "surferka", 15)) return;
                    snd(p, Sound.ITEM_FIRECHARGE_USE);
                    Vector v = p.getLocation().getDirection().normalize().multiply(2.5);
                    v.setY(1.5);
                    p.setVelocity(v);
                    title(p, "&bWędka Surferka", "&7Zostałeś przyciągnięty", 3);
                    surferClick.remove(p.getUniqueId());
                } else surferClick.put(p.getUniqueId(), now);
            }
            case "jajko_creepera" -> {
                if (spawn(p)) return;
                e.setCancelled(true);
                consume(p);
                AnarchiaCommand.spawnCreeper(p.getLocation());
            }
            case "cudowna_latarnia" -> {
                e.setCancelled(true);
                if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) plugin.special.useLantern(p, e.getClickedBlock());
            }
            case "rog_jednorozca" -> {
                e.setCancelled(true);
                plugin.special.useUnicorn(p);
            }
            case "smoczy_miecz" -> {
                if (cd(p, "smoczy", 60)) return;
                p.launchProjectile(EnderPearl.class, p.getLocation().getDirection().multiply(2));
            }
            case "blok_widmo" -> {
                e.setCancelled(true);
                if (spawn(p)) return;
                if (cd(p, "blokwidmo", 180)) return;
                Location at = e.getClickedBlock() != null ? e.getClickedBlock().getLocation().add(0.5, 1, 0.5) : p.getLocation();
                title(p, "", "&cPostawiłeś blok widmo", 4);
                snd(p, Sound.BLOCK_BEACON_ACTIVATE, 2f, 1f);
                at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
                at.getWorld().spawnParticle(Particle.LAVA, at.clone().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.02);
                for (Player o : at.getWorld().getPlayers()) {
                    if (o.equals(p) || o.getLocation().distance(at) > 10) continue;
                    if (plugin.special.reduceMaxHealth(o, "widmo", 10, 150, "&cBlok widmo", "&7Coś się dzieje z twoim zdrowiem...")) {
                        snd(o, Sound.BLOCK_BEACON_ACTIVATE, 2f, 1f);
                        widmo.put(o.getUniqueId(), System.currentTimeMillis() + 150_000L);
                    }
                }
            }
            case "balonik_z_helem" -> {
                e.setCancelled(true);
                if (spawn(p)) return;
                if (plugin.data.worldBlocked(p.getWorld())) return;
                consume(p);
                balloon(p.getLocation().add(0, 1, 0));
            }
            case "wata_cukrowa" -> {
                e.setCancelled(true);
                cottonCandy(p);
            }
            case "sakiewka_dropu" -> {
                e.setCancelled(true);
                msg(p, "&aOtwieranie worka...");
                snd(p, Sound.BLOCK_BARREL_OPEN);
                plugin.gui.openSack(p);
            }
            case "anty_cobweb" -> {
                e.setCancelled(true);
                if (cd(p, "antycobweb", 20)) return;
                Location l = p.getLocation();
                for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++) {
                    if (x * x + y * y + z * z > 9) continue;
                    Block b = l.getWorld().getBlockAt(l.getBlockX() + x, l.getBlockY() + y, l.getBlockZ() + z);
                    if (b.getType() == Material.COBWEB) b.setType(Material.AIR);
                }
                title(p, "&d&lANTY COBWEB", "&7Pajęczyny zostały &fusunięte&7!", 3);
                snd(p, Sound.ENTITY_EXPERIENCE_ORB_PICKUP);
            }
            case "magiczny_cukierek" -> {
                e.setCancelled(true);
                effect(p, PotionEffectType.SPEED, 100, 4);
                title(p, "&dMmm... pyszne!", "&7Szybkość &fV &7na &f5 sekund&7!", 3);
                snd(p, Sound.ENTITY_PLAYER_BURP);
                consume(p);
            }
            case "zatruty_trunek" -> {
                e.setCancelled(true);
                Location l = p.getLocation();
                consume(p);
                snd(p, Sound.ENTITY_SPLASH_POTION_THROW);
                new BukkitRunnable() {
                    int n = 0;
                    @Override public void run() {
                        if (n++ >= 15) { cancel(); return; }
                        for (Player o : l.getWorld().getPlayers()) {
                            if (o.equals(p) || o.getLocation().distance(l) > 4.5) continue;
                            effect(o, PotionEffectType.POISON, 20, 4);
                            effect(o, PotionEffectType.SLOWNESS, 20, 4);
                        }
                    }
                }.runTaskTimer(plugin, 0L, 40L);
            }
            case "plecak_drakuli" -> {
                e.setCancelled(true);
                plugin.gui.openBag(p);
            }
            case "nieskonczona_fajerwerka" -> {
                e.setCancelled(true);
                Location l = p.getLocation().add(0, 1, 0);
                Firework fw = l.getWorld().spawn(l, Firework.class);
                FireworkMeta fm = fw.getFireworkMeta();
                fm.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE).withColor(Color.RED).build());
                fm.setPower(0);
                fw.setFireworkMeta(fm);
                Bukkit.getScheduler().runTaskLater(plugin, fw::detonate, 1L);
                snd(p, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH);
            }
            case "anarchiczny_trojzab" -> {
                if (cd(p, "anarchicznytrojzab", 10)) e.setCancelled(true);
            }
            case "wedka_guardiania" -> {
                if (cd(p, "wedkaguardiania", 180)) return;
                new BukkitRunnable() {
                    int n = 0;
                    @Override public void run() {
                        if (n++ >= 30 || !p.isOnline()) { cancel(); return; }
                        if (!"wedka_guardiania".equals(main(p))) {
                            title(p, " ", "&cStrażnik zerwał się z żyłki i zniknął!", 3);
                            cancel();
                            return;
                        }
                        for (Entity en : p.getNearbyEntities(6, 6, 6))
                            if (en instanceof Player o && !o.equals(p)) effect(o, PotionEffectType.MINING_FATIGUE, 60, 0);
                    }
                }.runTaskTimer(plugin, 0L, 20L);
            }
            case "super_marchewka" -> {
                e.setCancelled(true);
                plugin.special.useCarrot(p);
            }
            case "gorace_mleko" -> {
                e.setCancelled(true);
                consume(p);
                for (PotionEffectType t : new PotionEffectType[]{PotionEffectType.BAD_OMEN, PotionEffectType.BLINDNESS, PotionEffectType.MINING_FATIGUE,
                        PotionEffectType.NAUSEA, PotionEffectType.POISON, PotionEffectType.SLOWNESS, PotionEffectType.WEAKNESS, PotionEffectType.WITHER, PotionEffectType.DARKNESS})
                    p.removePotionEffect(t);
                snd(p, Sound.ENTITY_GENERIC_DRINK);
                title(p, "&9Gorące Mleko", "&7Usunięto &9negatywne efekty&7!", 2);
            }
            case "wyrzutnia_hydro_klatki" -> {
                e.setCancelled(true);
                if (spawn(p)) return;
                if (cd(p, "hydro", 179)) return;
                Fireball f = p.launchProjectile(Fireball.class, p.getLocation().getDirection().normalize());
                f.setYield(0f);
                f.setIsIncendiary(false);
                tag(f, "hydro");
                f.getPersistentDataContainer().set(TAG, PersistentDataType.STRING, p.getUniqueId().toString());
                countdown(p, "&fStrzał z &3Hydro klatki &fza: &b", 179);
            }
            default -> { }
        }
    }

    private void countdown(Player p, String text, int seconds) {
        new BukkitRunnable() {
            int left = seconds;
            @Override public void run() {
                if (left <= 0 || !p.isOnline()) { cancel(); return; }
                int m = left / 60, s = left % 60;
                actionBar(p, text + (m > 0 ? m + "m " + s + "s" : s + "s"));
                left--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void balloon(Location start) {
        Location l = start.clone();
        new BukkitRunnable() {
            @Override public void run() {
                if (l.getY() >= l.getWorld().getMaxHeight() - 1) { cancel(); return; }
                Block b = l.getBlock();
                if (b.getType() == Material.BEDROCK) { cancel(); return; }
                if (!b.getType().isAir()) b.breakNaturally();
                l.add(0, 1, 0);
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    private void cottonCandy(Player p) {
        consume(p);
        int r = rnd.nextInt(5);
        String name, slot;
        ItemStack target;
        PlayerInventoryHolder h = new PlayerInventoryHolder(p);
        if (r == 4 && p.getInventory().getChestplate() != null && p.getInventory().getChestplate().getType() == Material.ELYTRA) {
            name = "Elytra"; slot = "chest";
        } else {
            if (r == 4) r = rnd.nextInt(4);
            switch (r) {
                case 0 -> { name = "Buty"; slot = "boots"; }
                case 1 -> { name = "Spodnie"; slot = "legs"; }
                case 2 -> { name = "Klata"; slot = "chest"; }
                default -> { name = "Hełm"; slot = "helmet"; }
            }
        }
        target = h.get(slot);
        if (target == null || target.getType() == Material.AIR) {
            title(p, "&cBłąd!", "&7Nie posiadasz przedmiotu: &f" + name + "&7!", 2);
            return;
        }
        p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, p.getLocation().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.1);
        title(p, "&dWata cukrowa", "&7Rozpoczęto naprawę: &f" + name, 2);
        final String s = slot, n = name;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            ItemStack t = h.get(s);
            if (t != null && t.getItemMeta() instanceof Damageable d) {
                d.setDamage(0);
                t.setItemMeta((ItemMeta) d);
            }
            p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.1);
            title(p, "&aNaprawiono!", "&7Element: &f" + n, 2);
        }, 40L);
    }

    private static class PlayerInventoryHolder {
        final Player p;
        PlayerInventoryHolder(Player p) { this.p = p; }
        ItemStack get(String slot) {
            return switch (slot) {
                case "boots" -> p.getInventory().getBoots();
                case "legs" -> p.getInventory().getLeggings();
                case "chest" -> p.getInventory().getChestplate();
                default -> p.getInventory().getHelmet();
            };
        }
    }

    // ===================== ZASIEG SKOKU / RUCH =====================

    @EventHandler(ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (frozen.contains(p.getUniqueId())) {
            Location f = e.getFrom();
            Location t = e.getTo();
            if (t != null && (f.getX() != t.getX() || f.getZ() != t.getZ() || t.getY() > f.getY())) e.setCancelled(true);
            return;
        }
        if (noJump.contains(p.getUniqueId()) && e.getTo() != null && e.getTo().getY() > e.getFrom().getY() && p.getVelocity().getY() > 0.1 && !p.isOnGround())
            p.setVelocity(p.getVelocity().setY(-0.1));
        if (nielota.contains(p.getUniqueId()) && p.isGliding()) {
            p.setGliding(false);
            effect(p, PotionEffectType.SLOW_FALLING, 10, 0);
        }
    }

    @EventHandler
    public void toggleGlide(EntityToggleGlideEvent e) {
        if (e.getEntity() instanceof Player p && nielota.contains(p.getUniqueId()) && e.isGliding()) e.setCancelled(true);
    }

    @EventHandler
    public void sneak(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (e.isSneaking() && p.isGliding() && "wzmocniona_elytra".equals(it().idOf(p.getInventory().getChestplate()))) plugin.special.elytraSneak(p);
    }

    // ===================== OBRAZENIA =====================

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void anyDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player v)) return;
        if (invulnerable.contains(v.getUniqueId())) { e.setCancelled(true); return; }
        // Totem ulaskawienia
        if (v.getHealth() - e.getFinalDamage() > 0) return;
        ItemStack main = v.getInventory().getItemInMainHand();
        ItemStack off = v.getInventory().getItemInOffHand();
        boolean m = "totem_ulaskawienia".equals(it().idOf(main));
        boolean o = !m && "totem_ulaskawienia".equals(it().idOf(off));
        if (!m && !o) return;
        e.setCancelled(true);
        if (m) v.getInventory().setItemInMainHand(null); else v.getInventory().setItemInOffHand(null);
        v.setFireTicks(0);
        v.teleport(plugin.data.respawnPoint());
        title(v, "", "&cZginąłeś!");
        AttributeInstance mh = v.getAttribute(Attribute.MAX_HEALTH);
        v.setHealth(mh != null ? mh.getValue() : 20);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void melee(EntityDamageByEntityEvent e) {
        // sledzenie ostatniego atakujacego (sakiewka) i walki (plecak)
        Player attacker = null;
        if (e.getDamager() instanceof Player pa) attacker = pa;
        if (e.getEntity() instanceof Player victim && attacker != null) {
            lastAttacker.put(victim.getUniqueId(), attacker.getUniqueId());
            lastAttackTime.put(victim.getUniqueId(), System.currentTimeMillis());
            plugin.gui.markCombat(victim);
            plugin.gui.markCombat(attacker);
            plugin.special.revealHit(victim);
        }
        // Olaf
        if (e.getEntity() instanceof Snowman sn && olafs.containsValue(sn)) {
            e.setCancelled(true);
            if (attacker == null) return;
            UUID owner = null;
            for (Map.Entry<UUID, Snowman> en : olafs.entrySet()) if (en.getValue().equals(sn)) owner = en.getKey();
            if (owner == null) return;
            Long last = olafCd.get(attacker.getUniqueId());
            if (last != null && System.currentTimeMillis() - last < 1000) return;
            olafCd.put(attacker.getUniqueId(), System.currentTimeMillis());
            int hits = olafHits.getOrDefault(owner, 3) - 1;
            if (hits > 0) {
                olafHits.put(owner, hits);
                title(attacker, "", "&3Olaf! &7Pozostało uderzeń: &b" + hits);
            } else {
                title(attacker, "", "&bOlaf! &7został zniszczony!");
                sn.remove();
                olafs.remove(owner);
                olafHits.remove(owner);
            }
            return;
        }
        // Arcus Magnus (strzala)
        if (e.getDamager() instanceof Arrow ar && "arcus_magnus".equals(src(ar)) && ar.getShooter() instanceof Player sh && e.getEntity() instanceof LivingEntity victim) {
            arcus(e, sh, victim);
            return;
        }
        if (attacker == null) return;
        String wid = it().idOf(attacker.getInventory().getItemInMainHand());
        // Mace
        if ("mace".equals(wid)) {
            if (e.getEntity().getWorld().getName().toLowerCase().contains("end")) title(attacker, " ", "&7Zadałeś: &c" + String.format(Locale.US, "%.1f", e.getFinalDamage() / 2) + " dmg");
            else e.setDamage(e.getDamage() * 0.1);
            return;
        }
        // tarcza (ofiara blokuje)
        if (e.getEntity() instanceof Player vic && vic.isBlocking()) {
            boolean sh = "piekielna_tarcza".equals(it().idOf(vic.getInventory().getItemInMainHand())) || "piekielna_tarcza".equals(it().idOf(vic.getInventory().getItemInOffHand()));
            if (sh && rnd.nextInt(100) < 25) {
                attacker.damage(e.getDamage());
                title(attacker, "&e", "&7gracz " + vic.getName() + " &fodbił&7 cios", 3);
            }
        }
        if (wid == null || !(e.getEntity() instanceof Player victim)) return;
        switch (wid) {
            case "marchewkowy_miecz" -> {
                if (cd(attacker, "marchewka", 60)) return;
                effect(victim, PotionEffectType.LEVITATION, 5, 0);
                frozen.add(victim.getUniqueId());
                Bukkit.getScheduler().runTaskLater(plugin, () -> frozen.remove(victim.getUniqueId()), 10L);
                title(victim, "&bZostałeś zamrożony!", "&7Zamroził Ciebie gracz &f" + attacker.getName(), 3);
                title(attacker, "", "&bZamroziłeś &3" + victim.getName() + "&b!", 3);
                msg(attacker, "&bZamroziłeś &3" + victim.getName() + "&b!");
                msg(victim, "&7Zostałeś &bzamrożony &7przez gracza &a" + attacker.getName());
                snd(victim, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 1.5f);
            }
            case "kosa" -> {
                if (cd(attacker, "kosa", 60)) return;
                effect(victim, PotionEffectType.BLINDNESS, 100, 1);
                effect(victim, PotionEffectType.WITHER, 100, 1);
                title(attacker, "&e", "&7Oślepiłeś &8" + victim.getName(), 3);
                title(victim, "&8Zostałeś oślepiony!", "&7oślepiony przez gracza &f" + attacker.getName(), 3);
            }
            case "siekiera_grincha" -> {
                if (cd(attacker, "siekiera", 60)) return;
                title(attacker, "&a", "&7Uderzyłeś &f" + victim.getName() + " &7siekierą &agrincha&7!", 3);
                title(victim, "&a", "&7Zostałeś uderzony &asiekierą grincha&7!", 3);
                victim.getWorld().strikeLightningEffect(victim.getLocation());
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (!victim.isDead()) victim.setHealth(Math.max(0, victim.getHealth() - victim.getHealth() * 0.3));
                }, 1L);
            }
            case "kroliczy_miecz" -> {
                if (cd(attacker, "kroliczymiecz", 60)) return;
                noJump.add(victim.getUniqueId());
                title(victim, "&3Królicza klątwa", "&7Nie możesz skakać przez 4 sekundy!", 4);
                effect(victim, PotionEffectType.JUMP_BOOST, 80, 128);
                Bukkit.getScheduler().runTaskLater(plugin, () -> noJump.remove(victim.getUniqueId()), 80L);
            }
            case "zatruty_olowek" -> {
                if (cd(attacker, "zatruty", 90)) return;
                snd(victim, Sound.BLOCK_NOTE_BLOCK_PLING);
                snd(attacker, Sound.BLOCK_NOTE_BLOCK_PLING);
                title(victim, "", "&aZostałeś zatruty przez ołówek!", 3);
                victim.removePotionEffect(PotionEffectType.WEAKNESS);
                victim.removePotionEffect(PotionEffectType.POISON);
                effect(victim, PotionEffectType.WEAKNESS, 600, 1);
                effect(victim, PotionEffectType.POISON, 600, 1);
            }
            case "splesniala_kanapka" -> {
                victim.removePotionEffect(PotionEffectType.GLOWING);
                effect(victim, PotionEffectType.GLOWING, 400, 0);
                consume(attacker);
            }
            case "lopata_grincha" -> {
                if (cd(attacker, "lopata", 10)) return;
                effect(victim, PotionEffectType.SLOWNESS, 20, 9);
                Location l = victim.getLocation();
                l.setYaw(rnd.nextFloat() * 360f);
                victim.teleport(l);
                title(victim, "", "&7Zostałeś uderzony &aŁopata Grincha&7!");
            }
            case "zlamane_serce" -> {
                effect(victim, PotionEffectType.SLOW_FALLING, 200, 1);
                effect(victim, PotionEffectType.SLOWNESS, 200, 1);
                snd(attacker, Sound.ENTITY_SHEEP_SHEAR);
                snd(victim, Sound.ENTITY_SHEEP_SHEAR);
                title(attacker, "", "&7Złamałeś &dserce &7gracza &f" + victim.getName());
                title(victim, "", "&7Twoje &dserduszko &7zostało złamane!");
                msg(victim, "&7Dostałeś klątwę &cZłamanego Serca &7od gracza &f" + attacker.getName());
                consume(attacker);
            }
            case "kostka_rubika" -> {
                consume(attacker);
                msg(attacker, "&7Otrzymałeś klątwę &6Kostki Rubika &7od gracza &f" + victim.getName());
                msg(victim, "&7Otrzymałeś klątwę &6Kostki Rubika &7od gracza &f" + attacker.getName());
                List<ItemStack> hot = new ArrayList<>();
                for (int i = 0; i < 9; i++) hot.add(victim.getInventory().getItem(i));
                Collections.shuffle(hot);
                for (int i = 0; i < 9; i++) victim.getInventory().setItem(i, hot.get(i));
            }
            case "piekielny_miecz" -> {
                victim.setFireTicks(100);
                if (victim.hasPotionEffect(PotionEffectType.FIRE_RESISTANCE)) {
                    new BukkitRunnable() {
                        int n = 0;
                        @Override public void run() {
                            if (n++ >= 5 || victim.isDead() || !victim.isOnline()) { cancel(); return; }
                            victim.damage(1.0);
                        }
                    }.runTaskTimer(plugin, 20L, 20L);
                }
            }
            case "excalibur" -> { /* licznik zabojstw przy smierci */ }
            default -> { }
        }
    }

    // ===================== ARCUS MAGNUS =====================

    private void arcus(EntityDamageByEntityEvent e, Player sh, LivingEntity victim) {
        UUID id = sh.getUniqueId();
        long now = System.currentTimeMillis();
        int stage;
        Long last = arcusLast.get(id);
        if (last != null && now - last < 3200) {
            stage = arcusStage.getOrDefault(id, 0) + 1;
            if (stage > 5) stage = 1;
        } else stage = 1;
        arcusStage.put(id, stage);
        double dmg;
        String hearts;
        switch (stage) {
            case 1 -> { dmg = 0.5; hearts = "1.0"; }
            case 2 -> { dmg = 1; hearts = "2.0"; }
            case 3 -> { dmg = 2; hearts = "4.0"; }
            case 4 -> { dmg = 4; hearts = "8.0"; }
            default -> { dmg = 8; hearts = "0.5"; arcusStage.put(id, 0); }
        }
        arcusBar(sh, "&aArcus Magnus &7ma aktywne &eCOMBO&7! Traf przeciwnika w czasie &a3200ms &7aby zadać mu &c" + hearts + "❤");
        if (victim instanceof Player vp) title(vp, "", "&aZostałeś trafiony przez &eArcus Magnusa&7! &c- " + hearts + "❤");
        e.setDamage(0);
        double fin = victim.getHealth() - dmg * 2;
        if (fin <= 0) victim.damage(1000, sh); else victim.setHealth(fin);
        snd(sh, Sound.ENTITY_ARROW_HIT_PLAYER);
        arcusLast.put(id, now);
    }

    private void arcusBar(Player p, String txt) {
        UUID id = p.getUniqueId();
        BossBar old = arcusBar.remove(id);
        if (old != null) p.hideBossBar(old);
        var ot = arcusTask.remove(id);
        if (ot != null) ot.cancel();
        BossBar bar = BossBar.bossBar(c(txt), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        arcusBar.put(id, bar);
        p.showBossBar(bar);
        arcusTask.put(id, new BukkitRunnable() {
            int n = 0;
            @Override public void run() {
                n++;
                if (n > 32 || !p.isOnline()) {
                    p.hideBossBar(bar);
                    arcusBar.remove(id, bar);
                    arcusTask.remove(id);
                    cancel();
                    return;
                }
                bar.progress(Math.max(0f, 1f - n / 32f));
            }
        }.runTaskTimer(plugin, 2L, 2L));
    }

    // ===================== STRZALY / POCISKI =====================

    @EventHandler
    public void launch(ProjectileLaunchEvent e) {
        Projectile pr = e.getEntity();
        if (!(pr.getShooter() instanceof Player p)) return;
        if (src(pr) != null) return;
        String id = it().idOf(p.getInventory().getItemInMainHand());
        if (id == null) id = it().idOf(p.getInventory().getItemInOffHand());
        if (id != null) tag(pr, id);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void bow(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        String id = it().idOf(e.getBow());
        if (id == null) return;
        tag(e.getProjectile(), id);
        if (id.equals("hydro_trojzab") && !e.isCancelled()) {
            if (spawn(p)) { e.setCancelled(true); return; }
            if (cd(p, "hydro_trojzab", 20)) { e.setCancelled(true); return; }
            if (p.isSneaking()) {
                e.setCancelled(true);
                Vector v = p.getLocation().getDirection().normalize().multiply(3);
                v.setY(v.getY() + 1.5);
                p.setVelocity(v);
                snd(p, Sound.ITEM_TRIDENT_RIPTIDE_3);
            } else {
                e.getProjectile().getPersistentDataContainer().set(TAG, PersistentDataType.STRING, "hydro_arrow");
                snd(p, Sound.ITEM_TRIDENT_THROW);
            }
            countdown(p, "&3Hydro Trójząb &b", 20);
        }
    }

    @EventHandler
    public void hit(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        String id = src(pr);
        String tg = pr.getPersistentDataContainer().get(TAG, PersistentDataType.STRING);
        Player shooter = pr.getShooter() instanceof Player s ? s : null;
        Entity target = e.getHitEntity();
        Player victim = target instanceof Player v ? v : null;
        Location loc = pr.getLocation();

        // ---- fireballe ----
        if (pr instanceof Fireball && id != null) {
            if (id.equals("bombarda")) {
                pr.remove();
                if (region(loc) || plugin.data.worldBlocked(loc.getWorld())) return;
                loc.getWorld().createExplosion(loc, 4f, false, false);
                int R = 5;
                for (int x = -R; x <= R; x++) for (int y = -R; y <= R; y++) for (int z = -R; z <= R; z++) {
                    if (x * x + y * y + z * z > R * R) continue;
                    Block b = loc.getWorld().getBlockAt(loc.getBlockX() + x, loc.getBlockY() + y, loc.getBlockZ() + z);
                    if (b.getType().isAir() || b.getType() == Material.BEDROCK) continue;
                    if (plugin.data.inType(b.getLocation(), "spawn")) continue;
                    b.setType(Material.AIR);
                }
                return;
            }
            if (id.equals("wyrzutnia_hydro_klatki")) {
                pr.remove();
                plugin.special.hydroHit(loc, shooter);
                return;
            }
        }
        if (pr instanceof DragonFireball && "rozgotowana_kukurydza".equals(id)) {
            loc.getWorld().createExplosion(loc, 3f, false, false);
            for (Player o : loc.getWorld().getPlayers()) {
                if (o.getLocation().distance(loc) > 7) continue;
                for (ItemStack arm : o.getInventory().getArmorContents()) {
                    if (arm == null || !(arm.getItemMeta() instanceof Damageable d)) continue;
                    int max = arm.getType().getMaxDurability();
                    d.setDamage(Math.min(max - 1, d.getDamage() + max / 5));
                    arm.setItemMeta((ItemMeta) d);
                }
            }
            return;
        }
        if (id == null && !"hydro_arrow".equals(tg)) return;

        // ---- hydro trojzab (strzala) ----
        if ("hydro_arrow".equals(tg)) {
            pr.remove();
            loc.getWorld().strikeLightningEffect(loc);
            loc.getWorld().playSound(loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, 1f);
            for (Player o : loc.getWorld().getPlayers()) {
                if (o.equals(shooter) || o.getLocation().distance(loc) > 8) continue;
                trueDamage(o, 7.5);
                double dx = o.getLocation().getX() - loc.getX(), dz = o.getLocation().getZ() - loc.getZ();
                double dist = Math.max(0.1, o.getLocation().distance(loc));
                o.setVelocity(new Vector(dx / dist * 2.5, 0.8, dz / dist * 2.5));
            }
            return;
        }
        if (shooter == null) return;

        switch (id) {
            case "luk_kupidyna" -> {
                if (victim == null || cd(shooter, "kupidyn", 60)) return;
                effect(victim, PotionEffectType.BLINDNESS, 200, 0);
            }
            case "sniezka" -> {
                if (victim == null) return;
                if (region(victim.getLocation()) || region(shooter.getLocation())) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                Location a = shooter.getLocation(), b = victim.getLocation();
                victim.teleport(a);
                shooter.teleport(b);
            }
            case "lewe_jajko" -> {
                if (victim == null) return;
                if (region(victim.getLocation()) || region(shooter.getLocation())) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                title(victim, "&eCOOO?!", "", 3);
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    title(victim, "&6JAJECZKO!", "", 3);
                    victim.setVelocity(new Vector(0, 3.5, 0));
                }, 20L);
                Bukkit.getScheduler().runTaskLater(plugin, () -> victim.setVelocity(new Vector(0, 2, 0)), 94L);
            }
            case "olaf" -> {
                if (victim == null) return;
                if (region(victim.getLocation()) || region(shooter.getLocation())) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                olaf(victim, shooter);
            }
            case "turbo_trap" -> {
                if (region(loc) || plugin.data.worldBlocked(loc.getWorld())) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                plugin.special.buildTrap(loc.getBlock().getLocation());
            }
            case "turbo_domek" -> {
                if (region(loc)) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                Location l = loc.getBlock().getLocation();
                if (!l.getBlock().getType().isAir()) l.add(0, 1, 0);
                plugin.special.buildHouse(l);
            }
            case "marchewkowa_kusza" -> {
                if (victim == null) return;
                if (region(victim.getLocation()) || region(shooter.getLocation())) { title(shooter, "", "&cNie możesz tego zrobić na spawnie!"); return; }
                if (cd(shooter, "marchewkowakusza", 60)) return;
                pr.remove();
                victim.teleport(shooter.getLocation());
                title(shooter, "&e", "&7Uderzyłeś &f" + victim.getName() + "&7 marchewkową kuszą!", 3);
                title(victim, "&e", "&7Zostałeś uderzony &amerchewkową kuszą&7!", 3);
                snd(victim, Sound.ENTITY_RABBIT_HURT);
            }
            case "sniezynka" -> {
                if (victim == null || cd(shooter, "sniezynka", 1)) return;
                effect(victim, PotionEffectType.SLOWNESS, 10, 254);
                effect(victim, PotionEffectType.JUMP_BOOST, 10, 127);
                snd(victim, Sound.BLOCK_GLASS_BREAK);
            }
            case "wedka_nielota" -> {
                if (victim == null || !(pr instanceof FishHook)) return;
                if (cd(shooter, "nielotav2", 30)) return;
                nielotaHit(shooter, victim);
            }
            default -> { }
        }
    }

    private void olaf(Player victim, Player shooter) {
        Snowman sn = victim.getWorld().spawn(victim.getLocation(), Snowman.class);
        sn.setDerp(false);
        olafs.put(victim.getUniqueId(), sn);
        olafHits.put(victim.getUniqueId(), 3);
        title(victim, "", "&bOlaf &7Zasłania Ci widok!");
        title(shooter, "", "&7Rzuciłeś jajko &bolafa&7!");
        new BukkitRunnable() {
            @Override public void run() {
                if (sn.isDead() || !victim.isOnline()) {
                    if (!sn.isDead()) sn.remove();
                    olafs.remove(victim.getUniqueId());
                    olafHits.remove(victim.getUniqueId());
                    cancel();
                    return;
                }
                sn.teleport(victim.getLocation().add(0, 1, 0));
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void nielotaHit(Player shooter, Player victim) {
        UUID id = victim.getUniqueId();
        int ver = nielotaVer.merge(id, 1, Integer::sum);
        nielota.add(id);
        title(shooter, "&a&lZłapałeś gracza!", "&7Złapany gracz: &e" + victim.getName(), 4);
        msg(shooter, "&aZłapałeś gracza &e" + victim.getName() + "&a!");
        title(victim, "&c&lZłapany!", "&7Złapany przez: &e" + shooter.getName(), 4);
        msg(victim, "&aZłapał Cię gracz &e" + shooter.getName() + "&a!");
        if (victim.isGliding()) victim.setGliding(false);
        BossBar old = nielotaBar.remove(id);
        if (old != null) victim.hideBossBar(old);
        BossBar bar = BossBar.bossBar(c("&cPosiadasz klątwę! Nie możesz latać przez &e15s"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        nielotaBar.put(id, bar);
        victim.showBossBar(bar);
        new BukkitRunnable() {
            int left = 15;
            @Override public void run() {
                if (nielotaVer.getOrDefault(id, 0) != ver || !victim.isOnline()) {
                    if (nielotaVer.getOrDefault(id, 0) != ver) { cancel(); return; }
                    nielota.remove(id);
                    nielotaBar.remove(id);
                    cancel();
                    return;
                }
                if (left <= 0) {
                    nielota.remove(id);
                    victim.hideBossBar(bar);
                    nielotaBar.remove(id);
                    nielotaVer.remove(id);
                    title(victim, "&c&lUwolniony!", "&7Klątwa została zdjęta!", 2);
                    msg(victim, "&cKlątwa została zdjęta!");
                    cancel();
                    return;
                }
                bar.name(c("&cPosiadasz klątwę! Nie możesz latać przez &e" + left + "s"));
                bar.progress(Math.max(0f, left / 15f));
                left--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    // ===================== KONSUMPCJA =====================

    @EventHandler(ignoreCancelled = true)
    public void consumeItem(PlayerItemConsumeEvent e) {
        String id = it().idOf(e.getItem());
        if (id == null) return;
        Player p = e.getPlayer();
        switch (id) {
            case "wampirze_jablko" -> {
                p.removePotionEffect(PotionEffectType.STRENGTH);
                effect(p, PotionEffectType.STRENGTH, 120, 1);
            }
            case "piernik" -> effect(p, PotionEffectType.HASTE, 200, 9);
            case "splesniala_kanapka" -> title(p, "&a", "&7co ty robisz?", 3);
            case "super_marchewka" -> e.setCancelled(true);
            default -> { }
        }
    }

    // ===================== ZNISZCZENIE / SPAWN =====================

    @EventHandler(ignoreCancelled = true, priority = EventPriority.HIGH)
    public void breakBlock(BlockBreakEvent e) {
        if (plugin.special.isLantern(e.getBlock())) {
            e.setCancelled(true);
            plugin.special.destroyLantern(e.getBlock(), e.getPlayer());
        }
    }

    @EventHandler
    public void explodeCreeper(EntityExplodeEvent e) {
        if (!(e.getEntity() instanceof Creeper c) || c.customName() == null) return;
        if (!plain(c.customName()).equals("Zainfekowany Creeper")) return;
        e.setCancelled(true);
        Location l = c.getLocation();
        for (Player p : l.getWorld().getPlayers()) {
            if (p.getLocation().distance(l) > 10) continue;
            p.getWorld().createExplosion(p.getLocation(), 4f, false, false);
            p.setHealth(Math.max(0.5, p.getHealth() - p.getHealth() * 0.5));
        }
    }

    // ===================== SMIERC / RESPAWN =====================

    @EventHandler(priority = EventPriority.HIGH)
    public void death(PlayerDeathEvent e) {
        Player v = e.getEntity();
        // plecak drakuli zostaje
        List<ItemStack> keep = new ArrayList<>();
        for (ItemStack d : new ArrayList<>(e.getDrops())) {
            if ("plecak_drakuli".equals(it().idOf(d))) { keep.add(d); e.getDrops().remove(d); }
        }
        if (!keep.isEmpty()) bagSave.put(v.getUniqueId(), keep);
        // sakiewka dropu / excalibur
        Player killer = v.getKiller();
        UUID lastId = lastAttacker.get(v.getUniqueId());
        Long lastT = lastAttackTime.get(v.getUniqueId());
        if (lastId != null && lastT != null && System.currentTimeMillis() - lastT < 300_000) {
            Player k = Bukkit.getPlayer(lastId);
            if (k != null && !k.equals(v)) {
                boolean has = false;
                for (ItemStack s : k.getInventory().getContents()) if ("sakiewka_dropu".equals(it().idOf(s))) has = true;
                if (has) {
                    Map<Integer, ItemStack> sack = plugin.data.sacks.computeIfAbsent(k.getUniqueId(), x -> new HashMap<>());
                    for (int slot = 0; slot < 41; slot++) {
                        ItemStack s = v.getInventory().getItem(slot);
                        if (s == null || s.getType() == Material.AIR || sack.containsKey(slot)) continue;
                        if (e.getDrops().remove(s)) sack.put(slot, s.clone());
                    }
                    plugin.data.save();
                }
            }
        }
        lastAttacker.remove(v.getUniqueId());
        lastAttackTime.remove(v.getUniqueId());
        if (killer != null) excalibur(killer);
    }

    @EventHandler
    public void respawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        plugin.special.resetScale(p);
        List<ItemStack> keep = bagSave.remove(p.getUniqueId());
        if (keep != null) Bukkit.getScheduler().runTaskLater(plugin, () -> { for (ItemStack i : keep) giveBack(p, i); }, 20L);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.special.resetScale(p), 20L);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        plugin.special.quit(p);
        plugin.clearCooldowns(p);
        BossBar ab = arcusBar.remove(p.getUniqueId());
        if (ab != null) p.hideBossBar(ab);
        nielota.remove(p.getUniqueId());
        nielotaVer.remove(p.getUniqueId());
        BossBar nb = nielotaBar.remove(p.getUniqueId());
        if (nb != null) p.hideBossBar(nb);
        Snowman sn = olafs.remove(p.getUniqueId());
        if (sn != null) sn.remove();
        plugin.data.save();
    }

    // ===================== EXCALIBUR =====================

    private void excalibur(Player k) {
        ItemStack tool = k.getInventory().getItemInMainHand();
        if (!"excalibur".equals(it().idOf(tool))) return;
        ItemMeta m = tool.getItemMeta();
        List<Component> lore = m.lore();
        if (lore == null) return;
        int idx = -1;
        for (int i = 0; i < lore.size(); i++) if (plain(lore.get(i)).contains("Aktualnie zabójstw")) { idx = i; break; }
        if (idx < 0) return;
        Matcher mt = Pattern.compile("(\\d+)\\s*$").matcher(plain(lore.get(idx)));
        int kills = mt.find() ? Integer.parseInt(mt.group(1)) : 0;
        kills++;
        StringBuilder bar = new StringBuilder();
        for (int i = 1; i <= 25; i++) bar.append(kills > 4 * i - 1 ? "&a&m " : "&f&m ");
        int pct = Math.min(100, kills);
        lore.set(idx, c(" &8» &7Aktualnie zabójstw: &f" + kills));
        if (idx + 1 < lore.size()) lore.set(idx + 1, c(" &8»&r  " + bar + "&r &e" + pct + "%"));
        if (kills > 99) {
            for (int i = 0; i < lore.size(); i++) if (plain(lore.get(i)).contains("Obrażenia od ataku")) lore.set(i, c(" &8»&7 Obrażenia od ataku: &f12.0"));
            Enchantment sharp = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("sharpness"));
            if (sharp != null) m.addEnchant(sharp, 7, true);
        }
        m.lore(lore);
        tool.setItemMeta(m);
        k.getInventory().setItemInMainHand(tool);
    }
}
