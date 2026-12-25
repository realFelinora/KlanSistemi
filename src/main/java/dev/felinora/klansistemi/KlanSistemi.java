package dev.felinora.klansistemi;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.ThrownPotion;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

public final class KlanSistemi extends JavaPlugin implements Listener {
    static final Pattern ISIM = Pattern.compile("[\\p{L}\\p{N}_]{3,16}");
    static final Pattern ETIKET = Pattern.compile("[\\p{L}\\p{N}]{2,5}");
    private static final Set<String> ZARARLI = Set.of("instant_damage", "harm", "poison", "weakness", "slowness", "slow",
            "wither", "blindness", "nausea", "confusion", "hunger", "mining_fatigue", "slow_digging", "levitation", "darkness");

    Mesaj mesaj;
    Veri veri;
    final Ekonomi eko = new Ekonomi();
    Istem istem;
    IsimEtiketi isimEtiketi;
    Efekt efekt;
    Kale kale;
    final Map<UUID, Map<String, Long>> davetler = new HashMap<>();
    final Map<String, Map<String, Long>> ittifakIstekleri = new HashMap<>();
    final Set<UUID> klanSohbeti = new HashSet<>();
    private final Map<UUID, BukkitTask> evBekleyen = new HashMap<>();
    private final Map<UUID, Long> evBekleme = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        mesaj = new Mesaj(this);
        mesaj.yukle();
        veri = new Veri(this);
        eko.kur();
        istem = new Istem(this);
        isimEtiketi = new IsimEtiketi(this);
        efekt = new Efekt(this);
        kale = new Kale(this);
        var pm = getServer().getPluginManager();
        pm.registerEvents(this, this);
        pm.registerEvents(istem, this);
        pm.registerEvents(efekt, this);
        pm.registerEvents(kale, this);
        pm.registerEvents(new Menu.Dinleyici(this), this);
        Komut k = new Komut(this);
        for (String c : List.of("klan", "kc", "ic")) {
            var cmd = Objects.requireNonNull(getCommand(c));
            cmd.setExecutor(k);
            cmd.setTabCompleter(k);
        }
        if (pm.getPlugin("PlaceholderAPI") != null) {
            new PapiGenisleme(this).register();
            getLogger().info("PlaceholderAPI: %klan_etiket% vb. hazir.");
        }
        for (Player p : Bukkit.getOnlinePlayers()) tabYenile(p);
        isimEtiketi.yenile();
        getServer().getScheduler().runTaskTimer(this, veri::kirlileriKaydet, 600L, 600L);
        long dk = Math.max(1, getConfig().getLong("xp.cevrimici-dakika", 10));
        getServer().getScheduler().runTaskTimer(this, this::cevrimiciXp, dk * 1200, dk * 1200);
        getLogger().info(veri.klanlar.size() + " klan yuklendi. Banka: " + (eko.var() ? "Vault bagli" : "kapali (Vault yok)"));
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers())
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu || p.getOpenInventory().getTopInventory().getHolder() instanceof Menu.DepoHolder)
                p.closeInventory();
        if (isimEtiketi != null) isimEtiketi.kapat();
        if (kale != null) kale.kapat();
        if (veri != null) veri.hepsiniKaydet();
    }

    @EventHandler
    public void servis(ServiceRegisterEvent e) {
        if (!eko.var()) eko.kur();
    }

    // ---------- seviye ----------

    private List<Map<?, ?>> seviyeler() {
        return getConfig().getMapList("seviyeler");
    }

    private static long sayi(Object o, long v) {
        return o instanceof Number n ? n.longValue() : v;
    }

    int seviye(Klan k) {
        int s = 1;
        var l = seviyeler();
        for (int i = 0; i < l.size(); i++) if (k.xp >= sayi(l.get(i).get("xp"), 0)) s = i + 1;
        return s;
    }

    int maxSeviye() {
        return Math.max(1, seviyeler().size());
    }

    long seviyeXp(int sev) {
        var l = seviyeler();
        return sev - 1 < l.size() && sev >= 1 ? sayi(l.get(sev - 1).get("xp"), 0) : Long.MAX_VALUE;
    }

    int maxUye(Klan k) {
        var l = seviyeler();
        return l.isEmpty() ? 10 : (int) sayi(l.get(seviye(k) - 1).get("uye"), 10);
    }

    int depoSatir(Klan k) {
        var l = seviyeler();
        return l.isEmpty() ? 3 : (int) Math.max(1, Math.min(6, sayi(l.get(seviye(k) - 1).get("depo-satir"), 3)));
    }

    void xpEkle(Klan k, long m) {
        if (m <= 0) return;
        int once = seviye(k);
        k.xp += m;
        k.kirli = true;
        int sonra = seviye(k);
        if (sonra > once) {
            depoBoyutla(k);
            efekt.seviyeAtladi(k, sonra);
        }
    }

    // ---------- xp bagisi ----------

    /** Vanilla seviye + ilerlemeden toplam XP puani (getTotalExperience komutla verilen XP'de yanlis). */
    static int toplamPuan(Player p) {
        int l = p.getLevel();
        double taban = l <= 16 ? l * l + 6 * l : l <= 31 ? 2.5 * l * l - 40.5 * l + 360 : 4.5 * l * l - 162.5 * l + 2220;
        return (int) Math.round(taban + p.getExp() * p.getExpToLevel());
    }

    /** /klan xp <miktar|hepsi>: oyuncunun kendi XP puanindan klana aktarir. */
    void xpBagisla(Player p, String arg) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (!getConfig().getBoolean("xp.bagis", true)) {
            mesaj.gonder(p, "bagis-kapali");
            return;
        }
        boolean sifir = arg.equalsIgnoreCase("sifirla") || arg.equalsIgnoreCase("sıfırla") || arg.equalsIgnoreCase("reset");
        if (sifir || arg.startsWith("-")) {
            if (k.uyeler.get(p.getUniqueId()).rutbe != Klan.Rutbe.LIDER) {
                mesaj.gonder(p, "sadece-lider");
                return;
            }
            if (sifir) {
                Menu.onay(this, p, k, mesaj.c("xp-sifirla-soru", "xp", k.xp), () -> {
                    k.xp = 0;
                    k.kirli = true;
                    depoBoyutla(k);
                    klanaDuyur(k, "xp-sifirlandi", "oyuncu", p.getName());
                }, () -> {});
                return;
            }
            long c;
            try {
                c = Long.parseLong(arg.substring(1));
            } catch (NumberFormatException e) {
                c = -1;
            }
            if (c <= 0) {
                mesaj.gonder(p, "sayi-gecersiz");
                return;
            }
            if (c > k.xp) {
                mesaj.gonder(p, "xp-cek-yetmiyor", "xp", c, "var", k.xp);
                return;
            }
            int once = seviye(k);
            k.xp -= c;
            k.kirli = true;
            if (seviye(k) < once) depoBoyutla(k);
            double oran = Math.max(0.0001, getConfig().getDouble("xp.bagis-orani", 1.0));
            p.giveExp((int) Math.min(Integer.MAX_VALUE, Math.round(c / oran)));
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.3f);
            klanaDuyur(k, "xp-cekti", "oyuncu", p.getName(), "xp", c, "toplam", k.xp);
            return;
        }
        int var = toplamPuan(p);
        int m;
        if (arg.equalsIgnoreCase("hepsi") || arg.equalsIgnoreCase("all")) m = var;
        else try {
            m = Integer.parseInt(arg);
        } catch (NumberFormatException e) {
            m = -1;
        }
        if (m <= 0) {
            mesaj.gonder(p, var > 0 ? "sayi-gecersiz" : "bagis-xp-yok");
            return;
        }
        if (m > var) {
            mesaj.gonder(p, "bagis-yetmiyor", "xp", m, "var", var);
            return;
        }
        int kalan = var - m;
        p.setExp(0);
        p.setLevel(0);
        p.setTotalExperience(0);
        p.giveExp(kalan);
        long kazanc = Math.max(1, Math.round(m * getConfig().getDouble("xp.bagis-orani", 1.0)));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, .7f);
        Particle yesil = parcacik("HAPPY_VILLAGER", "VILLAGER_HAPPY");
        if (yesil != null) p.getWorld().spawnParticle(yesil, p.getLocation().add(0, 1.2, 0), 20, .4, .5, .4, 0);
        klanaDuyur(k, "bagis-yapti", "oyuncu", p.getName(), "xp", kazanc);
        xpEkle(k, kazanc);
    }

    private void cevrimiciXp() {
        long m = getConfig().getLong("xp.cevrimici", 2);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Klan k = veri.klanOf(p.getUniqueId());
            if (k != null) xpEkle(k, m);
        }
    }

    // ---------- yardimcilar ----------

    List<Player> cevrimici(Klan k) {
        List<Player> l = new ArrayList<>();
        for (UUID u : k.uyeler.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) l.add(p);
        }
        return l;
    }

    void klanaDuyur(Klan k, String anahtar, Object... kv) {
        Component c = mesaj.c("klan-onek", "etiket", k.etiketBileseni()).append(mesaj.c(anahtar, kv));
        for (Player p : cevrimici(k)) p.sendMessage(c);
    }

    String rutbeAd(Klan.Rutbe r) {
        return mesaj.ham(r.anahtar());
    }

    void tabYenile(Player p) {
        if (isimEtiketi != null) isimEtiketi.yenile();
        if (!getConfig().getBoolean("tab-etiketi", true)) return;
        Klan k = veri.klanOf(p.getUniqueId());
        p.playerListName(k == null ? null : k.etiketBileseni().append(Component.space()).append(Component.text(p.getName())));
    }

    /** Surumler arasi adi degisen parcaciklar. */
    static Particle parcacik(String... adlar) {
        for (String a : adlar) {
            try {
                return Particle.valueOf(a);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }

    static boolean isimGecerli(String s) {
        return ISIM.matcher(s).matches();
    }

    boolean yasakli(String s) {
        String l = s.toLowerCase(Locale.forLanguageTag("tr"));
        for (String y : getConfig().getStringList("yasak-kelimeler")) if (!y.isEmpty() && l.contains(y.toLowerCase(Locale.forLanguageTag("tr")))) return true;
        return false;
    }

    // ---------- kurma ----------

    void kur(Player p, String isim, String etiket) {
        if (veri.klanOf(p.getUniqueId()) != null) {
            mesaj.gonder(p, "zaten-klanda");
            return;
        }
        if (!isimGecerli(isim)) {
            mesaj.gonder(p, "isim-gecersiz");
            return;
        }
        etiket = etiket.toUpperCase(Locale.forLanguageTag("tr"));
        if (!ETIKET.matcher(etiket).matches()) {
            mesaj.gonder(p, "etiket-gecersiz");
            return;
        }
        if (yasakli(isim) || yasakli(etiket)) {
            mesaj.gonder(p, "yasak-kelime");
            return;
        }
        if (veri.bul(isim) != null || veri.etiketVar(etiket) || veri.klanlar.containsKey(etiket.toLowerCase(Locale.forLanguageTag("tr")))) {
            mesaj.gonder(p, "isim-alinmis");
            return;
        }
        double ucret = getConfig().getDouble("kurma-ucreti", 0);
        if (ucret > 0 && eko.var() && !eko.cek(p, ucret)) {
            mesaj.gonder(p, "para-yetmiyor", "para", eko.bicim(ucret));
            return;
        }
        Klan k = new Klan(isim, etiket, System.currentTimeMillis());
        k.uyeler.put(p.getUniqueId(), new Klan.Uye(p.getUniqueId(), p.getName(), Klan.Rutbe.LIDER, System.currentTimeMillis()));
        veri.ekle(k);
        veri.kaydet(k);
        tabYenile(p);
        Bukkit.broadcast(mesaj.c("onek").append(mesaj.c("duyuru-kuruldu", "oyuncu", p.getName(), "etiket", k.etiketBileseni(), "isim", k.isim)));
        efekt.kuruldu(p, k);
    }

    // ---------- davet / katilma ----------

    void davetEt(Player kim, String ad) {
        Klan k = veri.klanOf(kim.getUniqueId());
        if (k == null) {
            mesaj.gonder(kim, "klanin-yok");
            return;
        }
        if (!k.izinli(kim.getUniqueId(), Klan.Izin.DAVET)) {
            mesaj.gonder(kim, "izin-yok");
            return;
        }
        Player h = Bukkit.getPlayerExact(ad);
        if (h == null) {
            mesaj.gonder(kim, "oyuncu-cevrimdisi", "oyuncu", ad);
            return;
        }
        if (veri.klanOf(h.getUniqueId()) != null) {
            mesaj.gonder(kim, "o-zaten-klanda", "oyuncu", h.getName());
            return;
        }
        if (k.uyeler.size() >= maxUye(k)) {
            mesaj.gonder(kim, "klan-dolu", "max", maxUye(k));
            return;
        }
        long sure = getConfig().getLong("davet-saniye", 120);
        davetler.computeIfAbsent(h.getUniqueId(), x -> new HashMap<>()).put(k.id, System.currentTimeMillis() + sure * 1000);
        var ayar = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofSeconds(sure)).build();
        Component katil = mesaj.c("davet-katil").hoverEvent(HoverEvent.showText(mesaj.c("davet-katil-ipucu", "isim", k.isim)))
                .clickEvent(ClickEvent.callback(a -> {
                    if (a instanceof Player x) katil(x, k.id, true);
                }, ayar));
        Component red = mesaj.c("davet-red").clickEvent(ClickEvent.callback(a -> {
            if (a instanceof Player x) {
                Map<String, Long> d = davetler.get(x.getUniqueId());
                if (d != null && d.remove(k.id) != null) {
                    mesaj.gonder(x, "davet-reddettin", "isim", k.isim);
                    klanaDuyur(k, "davet-reddedildi", "oyuncu", x.getName());
                }
            }
        }, ayar));
        h.sendMessage(mesaj.c("cizgi"));
        h.sendMessage(mesaj.c("davet-geldi", "etiket", k.etiketBileseni(), "isim", k.isim, "oyuncu", kim.getName()));
        h.sendMessage(Component.text("   ").append(katil).append(Component.text("   ")).append(red));
        h.sendMessage(mesaj.c("cizgi"));
        h.playSound(h.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.2f);
        klanaDuyur(k, "davet-gonderildi", "oyuncu", h.getName(), "kim", kim.getName());
    }

    /** davetli: davetle mi, acik klana mi katiliyor. */
    void katil(Player p, String klanId, boolean davetli) {
        Klan k = veri.klanlar.get(klanId);
        if (k == null) {
            mesaj.gonder(p, "klan-yok");
            return;
        }
        if (veri.klanOf(p.getUniqueId()) != null) {
            mesaj.gonder(p, "zaten-klanda");
            return;
        }
        Map<String, Long> d = davetler.get(p.getUniqueId());
        Long son = d == null ? null : d.get(k.id);
        boolean gecerli = son != null && son > System.currentTimeMillis();
        if (!gecerli && !k.acik) {
            mesaj.gonder(p, davetli ? "davet-gecersiz" : "klan-kapali");
            return;
        }
        if (k.uyeler.size() >= maxUye(k)) {
            mesaj.gonder(p, "klan-dolu", "max", maxUye(k));
            return;
        }
        if (d != null) d.remove(k.id);
        k.uyeler.put(p.getUniqueId(), new Klan.Uye(p.getUniqueId(), p.getName(), Klan.Rutbe.UYE, System.currentTimeMillis()));
        k.kirli = true;
        veri.uyeEkle(k, p.getUniqueId());
        tabYenile(p);
        klanaDuyur(k, "katildi", "oyuncu", p.getName());
        for (Player o : cevrimici(k)) o.playSound(o.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, .6f, 1.5f);
    }

    List<Klan> davetliOlduklari(Player p) {
        List<Klan> l = new ArrayList<>();
        Map<String, Long> d = davetler.get(p.getUniqueId());
        if (d == null) return l;
        long simdi = System.currentTimeMillis();
        d.entrySet().removeIf(e -> e.getValue() < simdi || !veri.klanlar.containsKey(e.getKey()));
        for (String id : d.keySet()) l.add(veri.klanlar.get(id));
        return l;
    }

    // ---------- ayrilma / atma / rutbe ----------

    void ayril(Player p) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        Klan.Uye u = k.uyeler.get(p.getUniqueId());
        if (u.rutbe == Klan.Rutbe.LIDER) {
            mesaj.gonder(p, k.uyeler.size() > 1 ? "lider-ayrilamaz" : "lider-dagitmali");
            return;
        }
        uyeCikar(k, p.getUniqueId());
        mesaj.gonder(p, "ayrildin", "isim", k.isim);
        klanaDuyur(k, "ayrildi", "oyuncu", p.getName());
    }

    private void uyeCikar(Klan k, UUID u) {
        k.uyeler.remove(u);
        k.kirli = true;
        veri.uyeCikar(u);
        klanSohbeti.remove(u);
        Player p = Bukkit.getPlayer(u);
        if (p != null) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu.DepoHolder dh && dh.klan == k) p.closeInventory();
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu m && m.klan == k) p.closeInventory();
            tabYenile(p);
        }
    }

    void at(Player kim, UUID hedef) {
        Klan k = veri.klanOf(kim.getUniqueId());
        if (k == null || !k.uyeler.containsKey(hedef)) return;
        Klan.Uye ben = k.uyeler.get(kim.getUniqueId()), o = k.uyeler.get(hedef);
        if (!k.izinli(kim.getUniqueId(), Klan.Izin.AT) || !ben.rutbe.ustunde(o.rutbe)) {
            mesaj.gonder(kim, "izin-yok");
            return;
        }
        uyeCikar(k, hedef);
        klanaDuyur(k, "atildi", "oyuncu", o.ad, "kim", kim.getName());
        Player p = Bukkit.getPlayer(hedef);
        if (p != null) mesaj.gonder(p, "atildin", "isim", k.isim);
    }

    void rutbeDegistir(Player kim, UUID hedef, boolean terfi) {
        Klan k = veri.klanOf(kim.getUniqueId());
        if (k == null || !k.uyeler.containsKey(hedef)) return;
        Klan.Uye ben = k.uyeler.get(kim.getUniqueId()), o = k.uyeler.get(hedef);
        Klan.Rutbe yeni = terfi ? o.rutbe.bir_ust() : o.rutbe.bir_alt();
        if (!k.izinli(kim.getUniqueId(), Klan.Izin.RUTBE) || !ben.rutbe.ustunde(o.rutbe) || !ben.rutbe.ustunde(yeni) || yeni == o.rutbe) {
            mesaj.gonder(kim, "izin-yok");
            return;
        }
        o.rutbe = yeni;
        k.kirli = true;
        klanaDuyur(k, terfi ? "terfi" : "tenzil", "oyuncu", o.ad, "rutbe", rutbeAd(yeni));
    }

    void devret(Player kim, UUID hedef) {
        Klan k = veri.klanOf(kim.getUniqueId());
        if (k == null || !k.uyeler.containsKey(hedef) || hedef.equals(kim.getUniqueId())) return;
        Klan.Uye ben = k.uyeler.get(kim.getUniqueId());
        if (ben.rutbe != Klan.Rutbe.LIDER) {
            mesaj.gonder(kim, "sadece-lider");
            return;
        }
        Klan.Uye o = k.uyeler.get(hedef);
        o.rutbe = Klan.Rutbe.LIDER;
        ben.rutbe = Klan.Rutbe.YARDIMCI;
        k.kirli = true;
        klanaDuyur(k, "devredildi", "oyuncu", o.ad, "kim", kim.getName());
    }

    void dagit(Player p) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) return;
        if (k.uyeler.get(p.getUniqueId()).rutbe != Klan.Rutbe.LIDER) {
            mesaj.gonder(p, "sadece-lider");
            return;
        }
        if (k.depo != null) k.depoIcerik = k.depo.getContents();
        for (ItemStack i : k.depoIcerik)
            if (i != null && !i.getType().isAir()) {
                mesaj.gonder(p, "once-depoyu-bosalt");
                return;
            }
        eko.yatir(p, k.banka);
        if (k.banka > 0) mesaj.gonder(p, "banka-sana-verildi", "para", eko.bicim(k.banka));
        kale.sok(k);
        List<UUID> uyeler = new ArrayList<>(k.uyeler.keySet());
        veri.sil(k);
        for (UUID u : uyeler) {
            klanSohbeti.remove(u);
            Player o = Bukkit.getPlayer(u);
            if (o != null) {
                if (o.getOpenInventory().getTopInventory().getHolder() instanceof Menu.DepoHolder
                        || o.getOpenInventory().getTopInventory().getHolder() instanceof Menu) o.closeInventory();
                tabYenile(o);
            }
        }
        Bukkit.broadcast(mesaj.c("onek").append(mesaj.c("duyuru-dagildi", "etiket", k.etiketBileseni(), "isim", k.isim)));
    }

    // ---------- depo ----------

    void depoAc(Player p) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (k.depo == null) {
            k.depo = Bukkit.createInventory(new Menu.DepoHolder(k), depoSatir(k) * 9, mesaj.c("depo-baslik", "etiket", k.etiketBileseni()));
            ItemStack[] ic = k.depoIcerik;
            for (int i = 0; i < ic.length && i < k.depo.getSize(); i++) k.depo.setItem(i, ic[i]);
            // seviye dustuyse (config degisti) tasan esyalar kaybolmasin
            for (int i = k.depo.getSize(); i < ic.length; i++)
                if (ic[i] != null) for (ItemStack r : k.depo.addItem(ic[i]).values()) p.getWorld().dropItemNaturally(p.getLocation(), r);
            ((Menu.DepoHolder) k.depo.getHolder()).inv = k.depo;
        }
        p.openInventory(k.depo);
        p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, .7f, 1f);
    }

    /** Seviye atlayinca depo buyur: aciklar kapatilir, icerik yeni envantere tasinir. */
    void depoBoyutla(Klan k) {
        if (k.depo == null || k.depo.getSize() == depoSatir(k) * 9) return;
        for (var v : new ArrayList<>(k.depo.getViewers())) v.closeInventory();
        k.depoIcerik = k.depo.getContents();
        k.depo = null;
        k.kirli = true;
    }

    // ---------- banka ----------

    void bankaYatir(Player p, double m) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null || !eko.var()) {
            mesaj.gonder(p, k == null ? "klanin-yok" : "banka-yok");
            return;
        }
        m = Math.floor(m * 100) / 100;
        if (m <= 0) {
            mesaj.gonder(p, "sayi-gecersiz");
            return;
        }
        if (!eko.cek(p, m)) {
            mesaj.gonder(p, "para-yetmiyor", "para", eko.bicim(m));
            return;
        }
        k.banka += m;
        k.kirli = true;
        klanaDuyur(k, "banka-yatirdi", "oyuncu", p.getName(), "para", eko.bicim(m), "toplam", eko.bicim(k.banka));
    }

    void bankaCek(Player p, double m) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null || !eko.var()) {
            mesaj.gonder(p, k == null ? "klanin-yok" : "banka-yok");
            return;
        }
        if (!k.izinli(p.getUniqueId(), Klan.Izin.BANKA_CEK)) {
            mesaj.gonder(p, "izin-yok");
            return;
        }
        m = Math.floor(m * 100) / 100;
        if (m <= 0 || m > k.banka) {
            mesaj.gonder(p, "banka-yetersiz", "para", eko.bicim(k.banka));
            return;
        }
        k.banka -= m;
        k.kirli = true;
        eko.yatir(p, m);
        klanaDuyur(k, "banka-cekti", "oyuncu", p.getName(), "para", eko.bicim(m), "toplam", eko.bicim(k.banka));
    }

    // ---------- ev ----------

    void evAyarla(Player p) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (!k.izinli(p.getUniqueId(), Klan.Izin.EV_AYARLA)) {
            mesaj.gonder(p, "izin-yok");
            return;
        }
        k.ev = p.getLocation().clone();
        k.kirli = true;
        klanaDuyur(k, "ev-ayarlandi", "oyuncu", p.getName());
    }

    void evIsinlan(Player p) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (k.ev == null || k.ev.getWorld() == null) {
            mesaj.gonder(p, "ev-yok");
            return;
        }
        long kalan = evBekleme.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis();
        if (kalan > 0 && !p.hasPermission("klansistemi.yonetici")) {
            mesaj.gonder(p, "ev-bekle", "saniye", kalan / 1000 + 1);
            return;
        }
        int sn = getConfig().getInt("ev.bekleme-saniye", 3);
        BukkitTask eski = evBekleyen.remove(p.getUniqueId());
        if (eski != null) eski.cancel();
        if (sn <= 0) {
            evGit(p, k);
            return;
        }
        final int[] t = {sn * 20};
        evBekleyen.put(p.getUniqueId(), getServer().getScheduler().runTaskTimer(this, () -> {
            if (!p.isOnline()) {
                evIptal(p, false);
                return;
            }
            if (t[0] <= 0) {
                evBekleyen.remove(p.getUniqueId()).cancel();
                evGit(p, k);
                return;
            }
            if (t[0] % 20 == 0) {
                p.sendActionBar(mesaj.c("ev-sayac", "saniye", t[0] / 20));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, .6f, 1.6f);
            }
            p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 6, .3, .6, .3, .2);
            t[0]--;
        }, 0L, 1L));
    }

    private void evGit(Player p, Klan k) {
        if (k.ev == null || k.ev.getWorld() == null) return;
        p.teleportAsync(k.ev).thenAccept(ok -> {
            if (ok) {
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, .8f, 1.2f);
                mesaj.gonder(p, "ev-isinlandi");
            }
        });
        evBekleme.put(p.getUniqueId(), System.currentTimeMillis() + getConfig().getLong("ev.tekrar-saniye", 30) * 1000);
    }

    private void evIptal(Player p, boolean mesajVer) {
        BukkitTask t = evBekleyen.remove(p.getUniqueId());
        if (t != null) {
            t.cancel();
            if (mesajVer) {
                mesaj.gonder(p, "ev-iptal");
                p.sendActionBar(Component.empty());
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void hareket(PlayerMoveEvent e) {
        if (!evBekleyen.containsKey(e.getPlayer().getUniqueId())) return;
        Location a = e.getFrom(), b = e.getTo();
        if (a.getBlockX() != b.getBlockX() || a.getBlockY() != b.getBlockY() || a.getBlockZ() != b.getBlockZ()) evIptal(e.getPlayer(), true);
    }

    // ---------- ittifak / dusman ----------

    void ittifakIste(Player p, String ad) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (!k.izinli(p.getUniqueId(), Klan.Izin.ITTIFAK)) {
            mesaj.gonder(p, "izin-yok");
            return;
        }
        Klan o = veri.bul(ad);
        if (o == null || o == k) {
            mesaj.gonder(p, "klan-yok");
            return;
        }
        if (k.muttefikler.contains(o.id)) {
            mesaj.gonder(p, "zaten-muttefik", "isim", o.isim);
            return;
        }
        int max = getConfig().getInt("max-muttefik", 3);
        if (k.muttefikler.size() >= max || o.muttefikler.size() >= max) {
            mesaj.gonder(p, "muttefik-limit", "max", max);
            return;
        }
        // karsi taraf zaten istemisse: kabul
        Map<String, Long> bize = ittifakIstekleri.get(k.id);
        if (bize != null && bize.getOrDefault(o.id, 0L) > System.currentTimeMillis()) {
            bize.remove(o.id);
            k.muttefikler.add(o.id);
            o.muttefikler.add(k.id);
            k.dusmanlar.remove(o.id);
            o.dusmanlar.remove(k.id);
            k.kirli = o.kirli = true;
            Bukkit.broadcast(mesaj.c("onek").append(mesaj.c("duyuru-ittifak", "a", k.etiketBileseni(), "b", o.etiketBileseni())));
            for (Player x : cevrimici(k)) x.playSound(x.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.2f);
            for (Player x : cevrimici(o)) x.playSound(x.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.2f);
            isimEtiketi.yenile();
            return;
        }
        ittifakIstekleri.computeIfAbsent(o.id, x -> new HashMap<>()).put(k.id, System.currentTimeMillis() + 300_000);
        klanaDuyur(k, "ittifak-gonderildi", "isim", o.isim);
        var ayar = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build();
        Component kabul = mesaj.c("ittifak-kabul-dugme").clickEvent(ClickEvent.callback(a -> {
            if (a instanceof Player x) ittifakIste(x, k.id);
        }, ayar));
        for (Player x : cevrimici(o))
            if (o.izinli(x.getUniqueId(), Klan.Izin.ITTIFAK)) {
                x.sendMessage(mesaj.c("onek").append(mesaj.c("ittifak-geldi", "etiket", k.etiketBileseni(), "isim", k.isim)));
                x.sendMessage(Component.text("   ").append(kabul));
            }
    }

    void ittifakBoz(Player p, String ad) {
        Klan k = veri.klanOf(p.getUniqueId());
        Klan o = veri.bul(ad);
        if (k == null || o == null || !k.muttefikler.contains(o.id)) {
            mesaj.gonder(p, "muttefik-degil");
            return;
        }
        if (!k.izinli(p.getUniqueId(), Klan.Izin.ITTIFAK)) {
            mesaj.gonder(p, "izin-yok");
            return;
        }
        k.muttefikler.remove(o.id);
        o.muttefikler.remove(k.id);
        k.kirli = o.kirli = true;
        klanaDuyur(k, "ittifak-bozuldu", "isim", o.isim);
        klanaDuyur(o, "ittifak-bozuldu", "isim", k.isim);
        isimEtiketi.yenile();
    }

    void dusmanIlan(Player p, String ad) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (!k.izinli(p.getUniqueId(), Klan.Izin.ITTIFAK)) {
            mesaj.gonder(p, "izin-yok");
            return;
        }
        Klan o = veri.bul(ad);
        if (o == null || o == k) {
            mesaj.gonder(p, "klan-yok");
            return;
        }
        if (k.dusmanlar.remove(o.id)) {
            k.kirli = true;
            Bukkit.broadcast(mesaj.c("onek").append(mesaj.c("duyuru-baris", "a", k.etiketBileseni(), "b", o.etiketBileseni())));
            isimEtiketi.yenile();
            return;
        }
        if (k.muttefikler.remove(o.id)) o.muttefikler.remove(k.id);
        k.dusmanlar.add(o.id);
        kale.savasIlanEtti(k);
        k.kirli = o.kirli = true;
        efekt.savas(k, o);
        isimEtiketi.yenile();
    }

    // ---------- sohbet ----------

    void klanSohbet(Player p, String yazi) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        Component c = mesaj.c("kc-bicim", "etiket", k.etiketBileseni(), "rutbe", rutbeAd(k.uyeler.get(p.getUniqueId()).rutbe),
                "oyuncu", p.getName(), "mesaj", yazi);
        for (Player o : cevrimici(k)) o.sendMessage(c);
        getLogger().info("[KC " + k.etiket + "] " + p.getName() + ": " + yazi);
    }

    void ittifakSohbet(Player p, String yazi) {
        Klan k = veri.klanOf(p.getUniqueId());
        if (k == null) {
            mesaj.gonder(p, "klanin-yok");
            return;
        }
        Component c = mesaj.c("ic-bicim", "etiket", k.etiketBileseni(), "oyuncu", p.getName(), "mesaj", yazi);
        Set<Player> alan = new HashSet<>(cevrimici(k));
        for (String id : k.muttefikler) {
            Klan o = veri.klanlar.get(id);
            if (o != null) alan.addAll(cevrimici(o));
        }
        for (Player o : alan) o.sendMessage(c);
        getLogger().info("[IC " + k.etiket + "] " + p.getName() + ": " + yazi);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void sohbet(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Klan k = veri.klanOf(p.getUniqueId());
        if (k != null && klanSohbeti.contains(p.getUniqueId())) {
            e.setCancelled(true);
            String yazi = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(e.message());
            getServer().getScheduler().runTask(this, () -> klanSohbet(p, yazi));
            return;
        }
        if (k == null || !getConfig().getBoolean("sohbet-etiketi", true)) return;
        var eski = e.renderer();
        Component etiket = k.etiketBileseni().hoverEvent(HoverEvent.showText(mesaj.c("etiket-ipucu", "isim", k.isim,
                "seviye", seviye(k), "uye", k.uyeler.size())));
        e.renderer((kaynak, ad, msj, izleyen) -> etiket.append(Component.space()).append(eski.render(kaynak, ad, msj, izleyen)));
    }

    // ---------- dost atesi ----------

    private static Player saldiran(Entity e) {
        if (e instanceof Player p) return p;
        if (e instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    /** Ayni klan (ya da ayara gore muttefik) birbirine vuramaz. */
    boolean korunuyor(Player a, Player b) {
        if (a.equals(b)) return false;
        Klan ka = veri.klanOf(a.getUniqueId()), kb = veri.klanOf(b.getUniqueId());
        if (ka == null || kb == null) return false;
        if (ka == kb) return !ka.dostAtesi;
        return ka.muttefikler.contains(kb.id) && !getConfig().getBoolean("muttefik-dost-atesi", false);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void hasar(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player kurban)) return;
        Player a = saldiran(e.getDamager());
        if (a != null && korunuyor(a, kurban)) {
            e.setCancelled(true);
            if (e.getDamager() instanceof Player) a.sendActionBar(mesaj.c("dost-atesi-kapali"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void iksir(PotionSplashEvent e) {
        ThrownPotion t = e.getPotion();
        if (!(t.getShooter() instanceof Player a)) return;
        boolean zararli = false;
        for (PotionEffect pe : t.getEffects())
            if (ZARARLI.contains(pe.getType().getKey().getKey())) zararli = true;
        if (!zararli) return;
        for (var ent : e.getAffectedEntities())
            if (ent instanceof Player b && korunuyor(a, b)) e.setIntensity(ent, 0);
    }

    @EventHandler(ignoreCancelled = true)
    public void hasarAldi(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && evBekleyen.containsKey(p.getUniqueId())) evIptal(p, true);
    }

    // ---------- XP ve istatistik ----------

    @EventHandler(priority = EventPriority.MONITOR)
    public void oldu(PlayerDeathEvent e) {
        Player kurban = e.getEntity(), katil = kurban.getKiller();
        Klan kk = veri.klanOf(kurban.getUniqueId());
        if (katil == null || katil.equals(kurban)) return;
        Klan ka = veri.klanOf(katil.getUniqueId());
        if (ka != null && ka == kk) return; // klan ici sayilmaz
        if (kk != null) {
            kk.olum++;
            kk.uyeler.get(kurban.getUniqueId()).olum++;
            kk.kirli = true;
        }
        if (ka != null) {
            ka.oldurme++;
            ka.uyeler.get(katil.getUniqueId()).oldurme++;
            boolean dusman = kk != null && ka.dusmanlar.contains(kk.id);
            long m = getConfig().getLong("xp.oyuncu", 10) * (dusman ? 2 : 1);
            katil.sendActionBar(mesaj.c(dusman ? "xp-kazandin-dusman" : "xp-kazandin", "xp", m));
            xpEkle(ka, m);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void mobOldu(EntityDeathEvent e) {
        if (e.getEntity() instanceof Player) return;
        Player katil = e.getEntity().getKiller();
        if (katil == null) return;
        Klan k = veri.klanOf(katil.getUniqueId());
        if (k != null) xpEkle(k, getConfig().getLong("xp.mob", 1));
    }

    // ---------- giris / cikis ----------

    @EventHandler
    public void giris(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Klan k = veri.klanOf(p.getUniqueId());
        if (k != null) {
            Klan.Uye u = k.uyeler.get(p.getUniqueId());
            u.ad = p.getName();
            u.sonGorulme = System.currentTimeMillis();
            k.kirli = true;
        }
        tabYenile(p);
        if (!davetliOlduklari(p).isEmpty())
            getServer().getScheduler().runTaskLater(this, () -> mesaj.gonder(p, "bekleyen-davet", "sayi", davetliOlduklari(p).size()), 40L);
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        Klan k = veri.klanOf(p.getUniqueId());
        if (k != null) {
            k.uyeler.get(p.getUniqueId()).sonGorulme = System.currentTimeMillis();
            k.kirli = true;
        }
        evIptal(p, false);
        isimEtiketi.cikti(p);
    }

    /** Depo kapaninca icerik kaydedilmek uzere isaretlenir. */
    void depoKapandi(Klan k, Inventory inv) {
        k.depoIcerik = inv.getContents();
        k.kirli = true;
    }
}
