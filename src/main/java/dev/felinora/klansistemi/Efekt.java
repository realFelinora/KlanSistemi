package dev.felinora.klansistemi;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.*;

/** Kamerada iyi duran anlar: klan kurma, seviye atlama, savas ilani. Hepsi config'den kapatilabilir. */
final class Efekt implements Listener {
    private static final String ISARET = "klansistemi-fisek";
    /** 1.20.5 REDSTONE -> DUST oldu. */
    private static final Particle TOZ = KlanSistemi.parcacik("DUST", "REDSTONE");
    private final KlanSistemi pl;

    Efekt(KlanSistemi pl) {
        this.pl = pl;
    }

    private boolean acik(String ad) {
        return pl.getConfig().getBoolean("efektler." + ad, true);
    }

    static Color renk(Klan k) {
        return Color.fromRGB(k.renk.value());
    }

    // ---------- havai fisek ----------

    void fisek(Location l, Color ana, Color solma, FireworkEffect.Type tip, int guc) {
        if (l.getWorld() == null) return;
        Firework f = l.getWorld().spawn(l, Firework.class);
        f.setMetadata(ISARET, new FixedMetadataValue(pl, true));
        FireworkMeta m = f.getFireworkMeta();
        m.addEffect(FireworkEffect.builder().with(tip).withColor(ana).withFade(solma).withTrail().withFlicker().build());
        m.setPower(0);
        f.setFireworkMeta(m);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (f.isValid()) f.detonate();
        }, guc);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void fisekHasari(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Firework f && f.hasMetadata(ISARET)) e.setCancelled(true);
    }

    // ---------- klan kuruldu ----------

    void kuruldu(Player p, Klan k) {
        p.showTitle(Title.title(k.etiketBileseni(), pl.mesaj.c("kuruldu-alt", "isim", k.isim),
                Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(2800), Duration.ofMillis(700))));
        p.playSound(p.getLocation(), Sound.ITEM_GOAT_HORN_SOUND_0, 1f, 1f);
        Particle totem = KlanSistemi.parcacik("TOTEM_OF_UNDYING", "TOTEM");
        if (totem != null) p.getWorld().spawnParticle(totem, p.getLocation().add(0, 1, 0), 80, .5, .8, .5, .45);
        if (!acik("kurma-kutlamasi")) return;
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, .8f, 1f);
        Color c = renk(k);
        // etrafinda sirayla patlayan 5 fisek
        for (int i = 0; i < 5; i++) {
            final int n = i;
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (!p.isOnline()) return;
                double a = n * Math.PI * 2 / 5;
                Location l = p.getLocation().add(Math.cos(a) * 3, 2.5 + n * .4, Math.sin(a) * 3);
                fisek(l, c, Color.WHITE, n == 4 ? FireworkEffect.Type.BALL_LARGE : FireworkEffect.Type.BURST, 2);
            }, 6L + i * 5L);
        }
    }

    // ---------- seviye atladi ----------

    void seviyeAtladi(Klan k, int sev) {
        for (Player p : pl.cevrimici(k)) {
            p.showTitle(Title.title(pl.mesaj.c("seviye-atladi-baslik", "seviye", sev), pl.mesaj.c("seviye-atladi-alt",
                            "uye", pl.maxUye(k), "depo", pl.depoSatir(k) * 9),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(600))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            if (acik("seviye-efekti")) sarmal(p, k);
        }
    }

    /** Oyuncunun etrafinda yukselen cift sarmal + tepede fisek. */
    private void sarmal(Player p, Klan k) {
        Particle.DustOptions toz = new Particle.DustOptions(renk(k), 1.4f);
        Particle cubuk = KlanSistemi.parcacik("END_ROD");
        p.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 1.4f);
        final int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(pl, g -> {
            if (!p.isOnline() || t[0] > 40) {
                g.cancel();
                if (p.isOnline()) {
                    fisek(p.getLocation().add(0, 3.2, 0), renk(k), Color.WHITE, FireworkEffect.Type.STAR, 1);
                    p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                }
                return;
            }
            Location o = p.getLocation();
            double y = t[0] * .06;
            for (int kol = 0; kol < 2; kol++) {
                double a = t[0] * .45 + kol * Math.PI;
                double r = 1.1 - t[0] * .012;
                Location l = o.clone().add(Math.cos(a) * r, y, Math.sin(a) * r);
                p.getWorld().spawnParticle(TOZ, l, 2, 0, 0, 0, 0, toz);
                if (cubuk != null && t[0] % 2 == 0) p.getWorld().spawnParticle(cubuk, l, 1, 0, 0, 0, 0);
            }
            if (t[0] % 8 == 0) p.playSound(o, Sound.BLOCK_NOTE_BLOCK_CHIME, .6f, .8f + t[0] * .03f);
            t[0]++;
        }, 0L, 1L);
    }

    // ---------- savas ilani ----------

    void savas(Klan a, Klan b) {
        Bukkit.broadcast(pl.mesaj.c("onek").append(pl.mesaj.c("duyuru-savas", "a", a.etiketBileseni(), "b", b.etiketBileseni())));
        Set<Player> taraflar = new LinkedHashSet<>(pl.cevrimici(a));
        taraflar.addAll(pl.cevrimici(b));
        for (Player x : Bukkit.getOnlinePlayers())
            if (!taraflar.contains(x)) x.playSound(x.getLocation(), Sound.EVENT_RAID_HORN, .4f, 1f);
        if (!acik("savas-sinematigi")) {
            for (Player x : taraflar) x.playSound(x.getLocation(), Sound.EVENT_RAID_HORN, .4f, 1f);
            return;
        }
        Component alt = a.etiketBileseni().append(pl.mesaj.c("savas-alt-orta")).append(b.etiketBileseni());
        BossBar bar = BossBar.bossBar(pl.mesaj.c("savas-bar", "a", a.etiketBileseni(), "b", b.etiketBileseni()), 1f,
                BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        for (Player x : taraflar) {
            // 1) karanlik nabiz + gok gurultusu
            x.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0, false, false, false));
            x.playSound(x.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1f, .7f);
            x.playSound(x.getLocation(), Sound.EVENT_RAID_HORN, 1.5f, 1f);
            x.showBossBar(bar);
        }
        // 2) yazi + simsek + sarsinti
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            for (Player x : taraflar) {
                if (!x.isOnline()) continue;
                x.showTitle(Title.title(pl.mesaj.c("savas-baslik"), alt,
                        Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(3000), Duration.ofMillis(800))));
                Location l = x.getLocation();
                double aci = Math.random() * Math.PI * 2;
                x.getWorld().strikeLightningEffect(l.clone().add(Math.cos(aci) * 6, 0, Math.sin(aci) * 6));
                x.playSound(l, Sound.ENTITY_GENERIC_EXPLODE, .7f, .6f);
                x.playSound(l, Sound.ENTITY_WITHER_SPAWN, .5f, 1.3f);
                x.getWorld().spawnParticle(TOZ, l.clone().add(0, 1, 0), 60, 1.2, 1, 1.2, 0,
                        new Particle.DustOptions(Color.RED, 1.8f));
            }
            sars(taraflar, 0);
        }, 12L);
        // 3) bossbar 10 sn icinde erir
        final int[] t = {0};
        Bukkit.getScheduler().runTaskTimer(pl, g -> {
            t[0]++;
            bar.progress(Math.max(0f, 1f - t[0] / 200f));
            if (t[0] >= 200) {
                g.cancel();
                for (Player x : taraflar) if (x.isOnline()) x.hideBossBar(bar);
            }
        }, 1L, 1L);
    }

    /** Ekran sarsintisi: hasar sallanmasi (hasarsiz) birkac kez farkli yonlerden. */
    private void sars(Collection<Player> l, int n) {
        if (n >= 4) return;
        for (Player x : l) if (x.isOnline()) x.sendHurtAnimation((float) (Math.random() * 360));
        Bukkit.getScheduler().runTaskLater(pl, () -> sars(l, n + 1), 4L);
    }
}
