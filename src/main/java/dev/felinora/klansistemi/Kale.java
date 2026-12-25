package dev.felinora.klansistemi;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rotatable;
import org.bukkit.block.data.type.Dispenser;
import org.bukkit.entity.*;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.world.StructureGrowEvent;

import java.time.Duration;
import java.util.*;

/**
 * Klan kalesi: klan basina tek, sinirli boyutta korunan alan ve ortasinda sancak.
 * Savasta (ve savunan taraf oyundayken) dusman klana acilir; sancagi kiran savasi kazanir.
 */
final class Kale implements Listener {
    enum Durum { KORUMALI, SAVASTA, KALKANLI, DUSMUS }

    private static final class Baskin {
        int can;
        final int max;
        String saldiran;
        final BossBar bar;
        final Set<Player> izleyen = new HashSet<>();

        Baskin(int can, String saldiran, BossBar bar) {
            this.can = max = can;
            this.saldiran = saldiran;
            this.bar = bar;
        }
    }

    private static final Particle TOZ = KlanSistemi.parcacik("DUST", "REDSTONE");
    private final KlanSistemi pl;
    private final Map<String, Baskin> baskinlar = new HashMap<>();
    private final Map<UUID, String> neredeydi = new HashMap<>();

    Kale(KlanSistemi pl) {
        this.pl = pl;
        pl.getServer().getScheduler().runTaskTimer(pl, this::saniye, 20L, 20L);
    }

    void kapat() {
        for (Baskin b : baskinlar.values()) for (Player p : b.izleyen) p.hideBossBar(b.bar);
        baskinlar.clear();
    }

    // ---------- ayarlar ----------

    boolean acikMi() {
        return pl.getConfig().getBoolean("kale.acik", true);
    }

    private int ayar(String ad, int v) {
        return pl.getConfig().getInt("kale." + ad, v);
    }

    private int enBuyuk() {
        return Math.max(8, ayar("en-buyuk", 48));
    }

    int boyut(Klan k) {
        return Math.min(enBuyuk(), Math.max(8, ayar("boyut", 24) + (pl.seviye(k) - 1) * ayar("seviye-basina", 5)));
    }

    // ---------- alan ----------

    private boolean icinde(Klan k, World w, int x, int z) {
        Location s = k.kale;
        if (s == null || s.getWorld() == null || !s.getWorld().equals(w)) return false;
        int b = boyut(k), x0 = s.getBlockX() - b / 2, z0 = s.getBlockZ() - b / 2;
        return x >= x0 && x < x0 + b && z >= z0 && z < z0 + b;
    }

    Klan kaleAt(Location l) {
        if (!acikMi()) return null;
        for (Klan k : pl.veri.klanlar.values())
            if (k.kale != null && icinde(k, l.getWorld(), l.getBlockX(), l.getBlockZ())) return k;
        return null;
    }

    private Klan kaleAt(Block b) {
        return kaleAt(b.getLocation());
    }

    private static boolean ayniBlok(Block b, Location l) {
        return l != null && b.getX() == l.getBlockX() && b.getY() == l.getBlockY() && b.getZ() == l.getBlockZ() && b.getWorld().equals(l.getWorld());
    }

    private boolean sancak(Klan k, Block b) {
        return ayniBlok(b, k.kale);
    }

    /** Sancak ve altindaki destek blogu hicbir yolla sokulemez. */
    private boolean dokunulmaz(Klan k, Block b) {
        return sancak(k, b) || sancak(k, b.getRelative(BlockFace.UP));
    }

    // ---------- durum ----------

    static boolean savasta(Klan a, Klan b) {
        return a != b && (a.dusmanlar.contains(b.id) || b.dusmanlar.contains(a.id));
    }

    private boolean dusmaniVar(Klan k) {
        for (Klan o : pl.veri.klanlar.values()) if (savasta(k, o)) return true;
        return false;
    }

    private boolean savunmaci(Klan k, Klan.Uye u) {
        return u.rutbe.ordinal() >= k.kaleYetki.ordinal() || pl.getConfig().getString("kale.acilma", "yetkili").equalsIgnoreCase("herkes");
    }

    boolean savunanOyunda(Klan k) {
        for (Klan.Uye u : k.uyeler.values()) if (savunmaci(k, u) && Bukkit.getPlayer(u.id) != null) return true;
        return false;
    }

    private boolean dusmus(Klan k) {
        int gun = ayar("dusme-gun", 3);
        if (gun <= 0 || savunanOyunda(k)) return false;
        long son = k.kaleZaman;
        for (Klan.Uye u : k.uyeler.values()) if (savunmaci(k, u)) son = Math.max(son, u.sonGorulme);
        return System.currentTimeMillis() - son > gun * 86_400_000L;
    }

    /** Savastaki dusmana su an acik mi. */
    private boolean acik(Klan k) {
        long t = System.currentTimeMillis();
        return k.kalkanBitis <= t && (k.baskinBitis > t || savunanOyunda(k) || dusmus(k));
    }

    Durum durum(Klan k) {
        if (dusmus(k)) return Durum.DUSMUS;
        if (k.kalkanBitis > System.currentTimeMillis()) return Durum.KALKANLI;
        return acik(k) && dusmaniVar(k) ? Durum.SAVASTA : Durum.KORUMALI;
    }

    Component durumYazi(Klan k) {
        long kalan = Math.max(0, k.kalkanBitis - System.currentTimeMillis()) / 60_000;
        return pl.mesaj.c("kale-durum." + durum(k).name().toLowerCase(Locale.ROOT), "saat", kalan / 60, "dakika", kalan % 60);
    }

    private boolean saldirabilir(Player p, Klan k) {
        Klan pk = pl.veri.klanOf(p.getUniqueId());
        return pk != null && savasta(pk, k) && acik(k);
    }

    private boolean yapabilir(Player p, Klan k) {
        return k.uyeler.containsKey(p.getUniqueId()) || p.hasPermission("klansistemi.kale.gec") || dusmus(k) || saldirabilir(p, k);
    }

    /** Olay oyuncuya yasaksa iptal eder; true = engellendi. */
    private boolean engelle(Player p, Location l, Cancellable e) {
        Klan k = kaleAt(l);
        if (k == null || yapabilir(p, k)) return false;
        e.setCancelled(true);
        uyar(p, k);
        return true;
    }

    private void uyar(Player p, Klan k) {
        Klan pk = pl.veri.klanOf(p.getUniqueId());
        String a = k.kalkanBitis > System.currentTimeMillis() ? "kale-engel-kalkan"
                : pk != null && savasta(pk, k) ? "kale-engel-lider-yok" : "kale-engel";
        p.sendActionBar(pl.mesaj.c(a, "etiket", k.etiketBileseni()));
    }

    // ---------- kurma / kaldirma ----------

    private boolean lider(Player p, Klan k) {
        if (k == null) pl.mesaj.gonder(p, "klanin-yok");
        else if (k.uyeler.get(p.getUniqueId()).rutbe != Klan.Rutbe.LIDER) pl.mesaj.gonder(p, "sadece-lider");
        else return true;
        return false;
    }

    void kur(Player p) {
        Mesaj ms = pl.mesaj;
        Klan k = pl.veri.klanOf(p.getUniqueId());
        if (!lider(p, k)) return;
        if (!acikMi()) {
            ms.gonder(p, "kale-kapali");
            return;
        }
        if (k.kale != null) {
            ms.gonder(p, "kale-zaten");
            return;
        }
        long bekle = k.kaleZaman + ayar("tasima-saat", 24) * 3_600_000L - System.currentTimeMillis();
        if (k.kaleZaman > 0 && bekle > 0 && !p.hasPermission("klansistemi.yonetici")) {
            ms.gonder(p, "kale-tasima-bekle", "saat", bekle / 3_600_000 + 1);
            return;
        }
        Location l = p.getLocation().getBlock().getLocation();
        World w = l.getWorld();
        List<String> dunyalar = pl.getConfig().getStringList("kale.dunyalar");
        if (dunyalar.isEmpty() ? w.getEnvironment() != World.Environment.NORMAL : !dunyalar.contains(w.getName())) {
            ms.gonder(p, "kale-dunya");
            return;
        }
        Block b = l.getBlock();
        if (!b.getType().isAir() || !b.getRelative(BlockFace.DOWN).getType().isSolid()) {
            ms.gonder(p, "kale-zemin");
            return;
        }
        int uzak = ayar("spawn-uzaklik", 500);
        if (mesafe(l, w.getSpawnLocation()) - enBuyuk() / 2 < uzak) {
            ms.gonder(p, "kale-spawn", "blok", uzak);
            return;
        }
        int bosluk = ayar("bosluk", 100), yari = enBuyuk() / 2;
        for (Klan o : pl.veri.klanlar.values()) {
            if (o == k) continue;
            if (o.kale != null && w.equals(o.kale.getWorld()) && mesafe(l, o.kale) < enBuyuk() + bosluk) {
                ms.gonder(p, "kale-yakin", "etiket", o.etiketBileseni(), "blok", bosluk);
                return;
            }
            // baska klanin evinin ustune kurulup orasi calinmasin
            if (o.ev != null && w.equals(o.ev.getWorld()) && mesafe(l, o.ev) <= yari) {
                ms.gonder(p, "kale-baskasinin");
                return;
            }
        }
        for (Player o : w.getPlayers())
            if (!k.uyeler.containsKey(o.getUniqueId()) && o.getGameMode() != GameMode.SPECTATOR && mesafe(l, o.getLocation()) <= yari) {
                ms.gonder(p, "kale-yabanci");
                return;
            }
        k.kale = l;
        k.kaleZaman = System.currentTimeMillis();
        k.kirli = true;
        dik(k);
        if (b.getBlockData() instanceof Rotatable r) {
            r.setRotation(p.getFacing().getOppositeFace());
            b.setBlockData(r, false);
        }
        p.teleport(p.getLocation().add(p.getLocation().getDirection().setY(0).multiply(-1.5)));
        Bukkit.broadcast(ms.c("onek").append(ms.c("duyuru-kale", "etiket", k.etiketBileseni(), "isim", k.isim)));
        w.strikeLightningEffect(l);
        for (int i = 0; i < 4; i++) {
            double a = i * Math.PI / 2;
            pl.efekt.fisek(l.clone().add(.5 + Math.cos(a) * 3, 3, .5 + Math.sin(a) * 3), Efekt.renk(k), Color.WHITE, FireworkEffect.Type.BALL, 4 + i * 4);
        }
        for (Player o : pl.cevrimici(k)) {
            baslik(o, "kale-kuruldu-baslik", "kale-kuruldu-alt", "boyut", boyut(k));
            o.playSound(o.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 1f, 1f);
        }
        sinirGoster(p);
    }

    private static int mesafe(Location a, Location b) {
        return Math.max(Math.abs(a.getBlockX() - b.getBlockX()), Math.abs(a.getBlockZ() - b.getBlockZ()));
    }

    void kaldirSor(Player p) {
        Klan k = pl.veri.klanOf(p.getUniqueId());
        if (!lider(p, k)) return;
        if (k.kale == null) {
            pl.mesaj.gonder(p, "kale-yok");
            return;
        }
        Menu.onay(pl, p, k, pl.mesaj.c("menu.onay-kale-kaldir", "saat", ayar("tasima-saat", 24)), () -> {
            if (k.kale == null || pl.veri.klanOf(p.getUniqueId()) != k || !lider(p, k)) return;
            if (baskinVar(k)) {
                pl.mesaj.gonder(p, "kale-baskinda-olmaz");
                return;
            }
            sok(k);
            k.kaleZaman = System.currentTimeMillis();
            k.kirli = true;
            pl.klanaDuyur(k, "kale-kaldirildi", "oyuncu", p.getName());
        }, p::closeInventory);
    }

    /** Sancagi ve kale kaydini siler (kaldirma, klan dagitma). */
    void sok(Klan k) {
        baskinBitir(k);
        if (k.kale != null && k.kale.getWorld() != null && k.kale.getBlock().getType().name().endsWith("_BANNER"))
            k.kale.getBlock().setType(Material.AIR);
        k.kale = null;
    }

    private void dik(Klan k) {
        if (k.kale != null && k.kale.getWorld() != null) k.kale.getBlock().setType(k.afis(), false);
    }

    void yetkiDegistir(Player p, Klan k) {
        if (!lider(p, k)) return;
        k.kaleYetki = switch (k.kaleYetki) {
            case LIDER -> Klan.Rutbe.YARDIMCI;
            case YARDIMCI -> Klan.Rutbe.KIDEMLI;
            default -> Klan.Rutbe.LIDER;
        };
        k.kirli = true;
    }

    // ---------- sinir ----------

    void sinirGoster(Player p) {
        Klan k = pl.veri.klanOf(p.getUniqueId());
        if (k == null || k.kale == null || !p.getWorld().equals(k.kale.getWorld())) {
            pl.mesaj.gonder(p, k == null ? "klanin-yok" : "kale-yok");
            return;
        }
        Particle.DustOptions toz = new Particle.DustOptions(Efekt.renk(k), 1.6f);
        final int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(pl, g -> {
            if (!p.isOnline() || k.kale == null || !p.getWorld().equals(k.kale.getWorld()) || t[0]++ >= 40) {
                g.cancel();
                return;
            }
            int b = boyut(k);
            double x0 = k.kale.getBlockX() - b / 2, z0 = k.kale.getBlockZ() - b / 2, y = p.getLocation().getY();
            for (int i = 0; i <= b; i++)
                for (double h = .3; h < 4; h += 1.2) {
                    nokta(p, x0 + i, y + h, z0, toz);
                    nokta(p, x0 + i, y + h, z0 + b, toz);
                    nokta(p, x0, y + h, z0 + i, toz);
                    nokta(p, x0 + b, y + h, z0 + i, toz);
                }
        }, 0L, 8L);
    }

    private static void nokta(Player p, double x, double y, double z, Particle.DustOptions toz) {
        p.spawnParticle(TOZ, x, y, z, 1, 0, 0, 0, 0, toz);
    }

    // ---------- baskin ----------

    boolean baskinVar(Klan k) {
        return k.baskinBitis > System.currentTimeMillis();
    }

    private Baskin baskinKaydi(Klan k, Klan saldiran) {
        return baskinlar.computeIfAbsent(k.id, x -> new Baskin(Math.max(1, ayar("sancak-can", 20)), saldiran.id,
                BossBar.bossBar(Component.empty(), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_20)));
    }

    /** Dusman kaleye girdi ya da zarar verdi. Savunan oyundaysa sure bastan sayar, cikmissa uzamaz. */
    private void baskin(Klan k, Klan saldiran) {
        boolean yeni = !baskinVar(k);
        if (yeni || savunanOyunda(k)) {
            k.baskinBitis = System.currentTimeMillis() + Math.max(1, ayar("baskin-dakika", 15)) * 60_000L;
            k.kirli = true;
        }
        if (yeni) baskinBarKaldir(k);
        baskinKaydi(k, saldiran).saldiran = saldiran.id;
        if (!yeni) return;
        Bukkit.broadcast(pl.mesaj.c("onek").append(pl.mesaj.c("duyuru-baskin", "a", saldiran.etiketBileseni(), "b", k.etiketBileseni())));
        for (Player p : pl.cevrimici(k)) {
            baslik(p, "baskin-baslik", "baskin-savun", "etiket", saldiran.etiketBileseni());
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 2f, 1f);
        }
        for (Player p : pl.cevrimici(saldiran)) {
            baslik(p, "baskin-baslik", "baskin-saldir", "etiket", k.etiketBileseni());
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 2f, 1f);
        }
    }

    private void baskinBarKaldir(Klan k) {
        Baskin b = baskinlar.remove(k.id);
        if (b != null) for (Player p : b.izleyen) p.hideBossBar(b.bar);
    }

    private void baskinBitir(Klan k) {
        baskinBarKaldir(k);
        if (k.baskinBitis != 0) {
            k.baskinBitis = 0;
            k.kirli = true;
        }
    }

    private void saniye() {
        if (!acikMi()) {
            kapat();
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Klan k = kaleAt(p.getLocation());
            String simdi = k == null ? null : k.id, once = simdi == null ? neredeydi.remove(p.getUniqueId()) : neredeydi.put(p.getUniqueId(), simdi);
            if (k == null) continue;
            if (!simdi.equals(once)) p.sendActionBar(pl.mesaj.c("kale-giris", "etiket", k.etiketBileseni(), "isim", k.isim, "durum", durumYazi(k)));
            if (!p.isDead() && p.getGameMode() != GameMode.SPECTATOR && saldirabilir(p, k)) baskin(k, pl.veri.klanOf(p.getUniqueId()));
        }
        for (Klan k : new ArrayList<>(pl.veri.klanlar.values())) {
            if (k.kale == null || k.kale.getWorld() == null) continue;
            // sancak bir sekilde kaybolduysa ya da klan rengi degistiyse yenile
            if (k.sancakDonus <= System.currentTimeMillis() && k.kale.getWorld().isChunkLoaded(k.kale.getBlockX() >> 4, k.kale.getBlockZ() >> 4)
                    && k.kale.getBlock().getType() != k.afis()) dik(k);
            if (k.baskinBitis == 0) continue;
            if (!dusmaniVar(k)) {
                baskinBitir(k); // baris yapildi
            } else if (!baskinVar(k)) {
                baskinBitir(k);
                Bukkit.broadcast(pl.mesaj.c("onek").append(pl.mesaj.c("duyuru-kale-dayandi", "etiket", k.etiketBileseni())));
            } else barYenile(k);
        }
    }

    private void barYenile(Klan k) {
        Baskin b = baskinlar.get(k.id);
        if (b == null) { // sunucu yeniden basladi
            for (Klan o : pl.veri.klanlar.values()) if (savasta(k, o)) {
                b = baskinKaydi(k, o);
                break;
            }
            if (b == null) return;
        }
        long sn = Math.max(0, k.baskinBitis - System.currentTimeMillis()) / 1000;
        b.bar.name(pl.mesaj.c("baskin-bar", "etiket", k.etiketBileseni(), "can", b.can, "max", b.max,
                "sure", String.format("%d:%02d", sn / 60, sn % 60)));
        b.bar.progress(Math.max(0f, Math.min(1f, (float) b.can / b.max)));
        Set<Player> hedef = new HashSet<>(pl.cevrimici(k));
        Klan s = pl.veri.klanlar.get(b.saldiran);
        if (s != null) hedef.addAll(pl.cevrimici(s));
        for (Player p : b.izleyen) if (!hedef.contains(p)) p.hideBossBar(b.bar);
        for (Player p : hedef) if (!b.izleyen.contains(p)) p.showBossBar(b.bar);
        b.izleyen.clear();
        b.izleyen.addAll(hedef);
    }

    private void sancakVur(Player p, Klan k) {
        Klan pk = pl.veri.klanOf(p.getUniqueId());
        if (pk == k) {
            p.sendActionBar(pl.mesaj.c("sancak-kendi"));
            return;
        }
        if (pk == null || !savasta(pk, k) || !acik(k)) {
            uyar(p, k);
            return;
        }
        baskin(k, pk);
        Baskin b = baskinKaydi(k, pk);
        b.can--;
        Location l = k.kale.clone().add(.5, 1, .5);
        l.getWorld().spawnParticle(TOZ, l, 25, .35, .7, .35, 0, new Particle.DustOptions(Efekt.renk(k), 1.8f));
        l.getWorld().playSound(l, Sound.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, .8f, .7f + .8f * (1 - (float) b.can / b.max));
        if (b.can > 0) {
            barYenile(k);
            for (Player o : pl.cevrimici(k)) o.sendActionBar(pl.mesaj.c("sancak-vuruluyor", "can", b.can, "max", b.max));
            return;
        }
        fethet(p, pk, k);
    }

    private void fethet(Player p, Klan kazanan, Klan k) {
        Mesaj ms = pl.mesaj;
        baskinBitir(k);
        kazanan.dusmanlar.remove(k.id);
        k.dusmanlar.remove(kazanan.id);
        k.kalkanBitis = System.currentTimeMillis() + Math.max(0, ayar("kalkan-saat", 24)) * 3_600_000L;
        double oran = Math.max(0, Math.min(1, pl.getConfig().getDouble("kale.banka-payi", .25)));
        double para = pl.eko.var() ? Math.floor(k.banka * oran * 100) / 100 : 0;
        k.banka -= para;
        kazanan.banka += para;
        long xp = Math.max(0, pl.getConfig().getLong("kale.zafer-xp", 200));
        k.kirli = kazanan.kirli = true;
        Location l = k.kale.clone();
        k.sancakDonus = System.currentTimeMillis() + 5000;
        l.getBlock().setType(Material.AIR, false);
        Bukkit.broadcast(ms.c("onek").append(ms.c("duyuru-kale-dustu", "a", kazanan.etiketBileseni(), "b", k.etiketBileseni(), "oyuncu", p.getName())));
        for (Player o : pl.cevrimici(kazanan)) {
            baslik(o, "zafer-baslik", "zafer-alt", "etiket", k.etiketBileseni());
            o.playSound(o.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
        for (Player o : pl.cevrimici(k)) {
            baslik(o, "yenilgi-baslik", "yenilgi-alt", "etiket", kazanan.etiketBileseni(), "saat", ayar("kalkan-saat", 24));
            o.playSound(o.getLocation(), Sound.ENTITY_WITHER_DEATH, .5f, 1f);
        }
        pl.klanaDuyur(kazanan, para > 0 ? "zafer-odul-para" : "zafer-odul", "xp", xp, "para", para > 0 ? pl.eko.bicim(para) : "");
        if (para > 0) pl.klanaDuyur(k, "yenilgi-para", "para", pl.eko.bicim(para));
        l.getWorld().strikeLightningEffect(l);
        l.getWorld().playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, .7f);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3;
            pl.efekt.fisek(l.clone().add(.5 + Math.cos(a) * 3, 3 + i * .3, .5 + Math.sin(a) * 3), Efekt.renk(kazanan), Color.WHITE,
                    i == 5 ? FireworkEffect.Type.BALL_LARGE : FireworkEffect.Type.BURST, 2 + i * 5);
        }
        pl.isimEtiketi.yenile();
        // seviye atlatirsa yazisi ZAFER yazisinin ustune binmesin
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (pl.veri.klanlar.get(kazanan.id) == kazanan) pl.xpEkle(kazanan, xp);
        }, 90L);
    }

    /** Kalkanliyken kendisi savas ilan ederse kalkan duser. */
    void savasIlanEtti(Klan k) {
        if (k.kalkanBitis <= System.currentTimeMillis()) return;
        k.kalkanBitis = 0;
        k.kirli = true;
        pl.klanaDuyur(k, "kalkan-dustu");
    }

    private void baslik(Player p, String ust, String alt, Object... kv) {
        p.showTitle(Title.title(pl.mesaj.c(ust, kv), pl.mesaj.c(alt, kv),
                Title.Times.times(Duration.ofMillis(150), Duration.ofMillis(2800), Duration.ofMillis(600))));
    }

    // ---------- koruma: oyuncu ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void kir(BlockBreakEvent e) {
        Klan k = kaleAt(e.getBlock());
        if (k == null) return;
        if (sancak(k, e.getBlock())) {
            e.setCancelled(true);
            sancakVur(e.getPlayer(), k);
        } else if (dokunulmaz(k, e.getBlock())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(pl.mesaj.c("sancak-destek"));
        } else engelle(e.getPlayer(), e.getBlock().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void koy(BlockPlaceEvent e) {
        if (e instanceof BlockMultiPlaceEvent m) {
            for (var s : m.getReplacedBlockStates()) if (engelle(e.getPlayer(), s.getLocation(), e)) return;
        } else engelle(e.getPlayer(), e.getBlock().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void kovaDok(PlayerBucketEmptyEvent e) {
        engelle(e.getPlayer(), e.getBlock().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void kovaDoldur(PlayerBucketFillEvent e) {
        engelle(e.getPlayer(), e.getBlock().getLocation(), e);
    }

    private static boolean arazi(Material m) {
        String n = m.name();
        return n.endsWith("_HOE") || n.endsWith("_AXE") || n.endsWith("_SHOVEL") || n.endsWith("_SPAWN_EGG") || n.endsWith("HONEYCOMB")
                || m == Material.BONE_MEAL || m == Material.FLINT_AND_STEEL || m == Material.FIRE_CHARGE || n.endsWith("_DYE") || n.endsWith("INK_SAC");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void etkilesim(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || e.getAction() == Action.LEFT_CLICK_BLOCK) return;
        Klan k = kaleAt(b);
        if (k == null || yapabilir(e.getPlayer(), k)) return;
        if (e.getAction() == Action.PHYSICAL) {
            e.setCancelled(true);
            return;
        }
        boolean esya = e.getItem() != null && arazi(e.getItem().getType());
        if (b.getType().isInteractable()) e.setUseInteractedBlock(Event.Result.DENY);
        else if (!esya) return;
        if (esya) e.setUseItemInHand(Event.Result.DENY);
        uyar(e.getPlayer(), k);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void varlikTikla(PlayerInteractEntityEvent e) {
        if (korunan(e.getRightClicked())) engelle(e.getPlayer(), e.getRightClicked().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void zirhlik(PlayerArmorStandManipulateEvent e) {
        engelle(e.getPlayer(), e.getRightClicked().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void asma(HangingPlaceEvent e) {
        if (e.getPlayer() != null) engelle(e.getPlayer(), e.getEntity().getLocation(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void varlikKoy(EntityPlaceEvent e) {
        if (e.getPlayer() != null) engelle(e.getPlayer(), e.getEntity().getLocation(), e);
    }

    /** Kaledeki esya cerceveleri, zirhliklar, vagonlar, hayvanlar ve koyluler. Canavar ve oyuncu degil. */
    private static boolean korunan(Entity e) {
        return !(e instanceof Player) && !(e instanceof Enemy) && !(e instanceof Projectile) && !(e instanceof Item);
    }

    private static Player sebep(Entity e) {
        if (e instanceof Player p) return p;
        if (e instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        if (e instanceof TNTPrimed t && t.getSource() != null && t.getSource() != e) return sebep(t.getSource());
        return null;
    }

    private void varlikHasar(Entity kurban, Entity vuran, Cancellable e) {
        if (!korunan(kurban)) return;
        Player p = sebep(vuran);
        if (p != null) {
            engelle(p, kurban.getLocation(), e);
            return;
        }
        if (!(vuran instanceof TNTPrimed || vuran instanceof Creeper || vuran instanceof EnderCrystal || vuran instanceof Explosive)) return;
        Klan k = kaleAt(kurban.getLocation());
        if (k != null && !sahipsizPatlama(k)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void varlikVur(EntityDamageByEntityEvent e) {
        varlikHasar(e.getEntity(), e.getDamager(), e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void asiliKir(HangingBreakByEntityEvent e) {
        if (e.getRemover() != null) varlikHasar(e.getEntity(), e.getRemover(), e);
    }

    // ---------- koruma: patlama ----------

    /** Kimin patlattigi belli degilse (redstone, creeper, kristal) sadece baskin surerken ya da kale dusmusken kirar. */
    private boolean sahipsizPatlama(Klan k) {
        return dusmus(k) || baskinVar(k) && k.kalkanBitis <= System.currentTimeMillis();
    }

    private void patlama(List<Block> bloklar, Player p) {
        Set<Klan> vurulan = new HashSet<>();
        bloklar.removeIf(b -> {
            Klan k = kaleAt(b);
            if (k == null) return false;
            if (dokunulmaz(k, b) || !(p != null ? yapabilir(p, k) : sahipsizPatlama(k))) return true;
            vurulan.add(k);
            return false;
        });
        if (p == null) return;
        Klan pk = pl.veri.klanOf(p.getUniqueId());
        for (Klan k : vurulan) if (pk != null && savasta(pk, k) && acik(k)) baskin(k, pk);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void patladi(EntityExplodeEvent e) {
        patlama(e.blockList(), sebep(e.getEntity()));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void patladi(BlockExplodeEvent e) {
        patlama(e.blockList(), null);
    }

    // ---------- koruma: disaridan iceri ----------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void piston(BlockPistonExtendEvent e) {
        piston(e, e.getBlocks(), e.getDirection());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void piston(BlockPistonRetractEvent e) {
        piston(e, e.getBlocks(), e.getDirection());
    }

    private void piston(BlockPistonEvent e, List<Block> bloklar, BlockFace yon) {
        Klan sahip = kaleAt(e.getBlock());
        List<Block> hepsi = new ArrayList<>(bloklar);
        for (Block b : bloklar) hepsi.add(b.getRelative(yon));
        if (e instanceof BlockPistonExtendEvent) hepsi.add(e.getBlock().getRelative(yon));
        for (Block b : hepsi) {
            Klan k = kaleAt(b);
            if (k != null && (k != sahip || dokunulmaz(k, b))) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private boolean disaridan(Block kaynak, Block hedef) {
        Klan k = kaleAt(hedef);
        return k != null && k != kaleAt(kaynak);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void akis(BlockFromToEvent e) {
        if (disaridan(e.getBlock(), e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void firlatici(BlockDispenseEvent e) {
        if (e.getBlock().getBlockData() instanceof Dispenser d && disaridan(e.getBlock(), e.getBlock().getRelative(d.getFacing()))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void buyume(StructureGrowEvent e) {
        Klan sahip = kaleAt(e.getLocation());
        e.getBlocks().removeIf(s -> {
            Klan k = kaleAt(s.getLocation());
            return k != null && (k != sahip || dokunulmaz(k, s.getBlock()));
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void tutusma(BlockIgniteEvent e) {
        if (e.getPlayer() != null) engelle(e.getPlayer(), e.getBlock().getLocation(), e);
        else if (e.getIgnitingBlock() != null && disaridan(e.getIgnitingBlock(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void yanma(BlockBurnEvent e) {
        Klan k = kaleAt(e.getBlock());
        if (k != null && (dokunulmaz(k, e.getBlock()) || !sahipsizPatlama(k))) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void varlikDegistir(EntityChangeBlockEvent e) {
        Klan k = kaleAt(e.getBlock());
        if (k == null) return;
        Player p = sebep(e.getEntity());
        if (dokunulmaz(k, e.getBlock())) e.setCancelled(true);
        else if (p != null) engelle(p, e.getBlock().getLocation(), e);
        else if ((e.getEntity() instanceof Wither || e.getEntity() instanceof Enderman || e.getEntity() instanceof Ravager) && !sahipsizPatlama(k))
            e.setCancelled(true);
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        neredeydi.remove(e.getPlayer().getUniqueId());
        for (Baskin b : baskinlar.values()) b.izleyen.remove(e.getPlayer());
    }
}
