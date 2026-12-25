package dev.felinora.klansistemi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;

/** Butun klan menuleri. Depo ayri: gercek, paylasilan bir envanter (DepoHolder). */
final class Menu implements InventoryHolder {
    final Klan klan;
    private final Inventory inv;
    private final Map<Integer, Consumer<ClickType>> eylem = new HashMap<>();
    private final KlanSistemi pl;
    private final Player p;

    private Menu(KlanSistemi pl, Player p, Klan klan, int boyut, Component baslik) {
        this.pl = pl;
        this.p = p;
        this.klan = klan;
        inv = Bukkit.createInventory(this, boyut, baslik);
    }

    @Override
    public Inventory getInventory() {
        return inv;
    }

    private void koy(int slot, ItemStack i, Consumer<ClickType> e) {
        inv.setItem(slot, i);
        if (e != null) eylem.put(slot, e);
    }

    private void ac() {
        p.openInventory(inv);
    }

    // ---------- esya yardimcilari ----------

    static ItemStack oge(Material m, Component ad, List<Component> lore) {
        ItemStack i = new ItemStack(m);
        i.editMeta(meta -> {
            meta.displayName(ad.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            if (lore != null && !lore.isEmpty()) meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
        });
        return i;
    }

    static ItemStack kafa(UUID id, Component ad, List<Component> lore) {
        ItemStack i = oge(Material.PLAYER_HEAD, ad, lore);
        i.editMeta(SkullMeta.class, m -> {
            Player on = Bukkit.getPlayer(id);
            if (on != null) m.setPlayerProfile(on.getPlayerProfile());
            else m.setOwningPlayer(Bukkit.getOfflinePlayer(id));
        });
        return i;
    }

    private static ItemStack cam(Material m) {
        return oge(m, Component.text(" "), null);
    }

    private void cerceve(int satir, Material m) {
        for (int i = satir * 9; i < satir * 9 + 9; i++) koy(i, cam(m), null);
    }

    private void dolgu() {
        for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null) inv.setItem(i, cam(Material.GRAY_STAINED_GLASS_PANE));
    }

    private static String tarih(long t) {
        return new SimpleDateFormat("dd.MM.yyyy").format(new Date(t));
    }

    private String once(long t) {
        long dk = (System.currentTimeMillis() - t) / 60000;
        if (dk < 1) return pl.mesaj.ham("zaman.az-once");
        if (dk < 60) return pl.mesaj.ham("zaman.dakika").replace("<n>", "" + dk);
        if (dk < 1440) return pl.mesaj.ham("zaman.saat").replace("<n>", "" + dk / 60);
        return pl.mesaj.ham("zaman.gun").replace("<n>", "" + dk / 1440);
    }

    private static Component cubuk(long simdi, long hedef) {
        int dolu = hedef <= 0 || hedef == Long.MAX_VALUE ? 20 : (int) Math.min(20, simdi * 20 / hedef);
        return Component.text("|".repeat(dolu), NamedTextColor.GREEN).append(Component.text("|".repeat(20 - dolu), NamedTextColor.DARK_GRAY));
    }

    /** Klanin ozet satirlari (merkez, bilgi, siralama). */
    private List<Component> ozet(Klan k) {
        Mesaj ms = pl.mesaj;
        int sev = pl.seviye(k);
        long sonraki = pl.seviyeXp(sev + 1);
        List<Component> l = new ArrayList<>();
        if (!k.aciklama.isEmpty()) l.add(ms.oge("menu.ozet-aciklama", "aciklama", k.aciklama));
        Klan.Uye lider = k.lider();
        l.addAll(ms.liste("menu.ozet", "lider", lider == null ? "?" : lider.ad, "seviye", sev,
                "uye", k.uyeler.size(), "max", pl.maxUye(k), "cevrimici", pl.cevrimici(k).size(),
                "oldurme", k.oldurme, "olum", k.olum, "kurulus", tarih(k.kurulus),
                "durum", ms.c(k.acik ? "menu.durum-acik" : "menu.durum-kapali")));
        if (pl.eko.var()) l.add(ms.oge("menu.ozet-banka", "para", pl.eko.bicim(k.banka)));
        if (sev < pl.maxSeviye()) l.add(ms.oge("menu.ozet-xp", "cubuk", cubuk(k.xp - pl.seviyeXp(sev), sonraki - pl.seviyeXp(sev)),
                "xp", Mesaj.sayi(k.xp), "hedef", Mesaj.sayi(sonraki)));
        else l.add(ms.oge("menu.ozet-max"));
        return l;
    }

    // ---------- giris noktasi ----------

    static void merkez(KlanSistemi pl, Player p) {
        Klan k = pl.veri.klanOf(p.getUniqueId());
        if (k == null) klansiz(pl, p);
        else klanMenu(pl, p, k);
    }

    // ---------- klansiz ----------

    static void klansiz(KlanSistemi pl, Player p) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, null, 27, ms.c("menu.klansiz-baslik"));
        m.koy(11, oge(Material.WHITE_BANNER, ms.oge("menu.kur"), ms.liste("menu.kur-lore",
                "ucret", pl.eko.var() && pl.getConfig().getDouble("kurma-ucreti", 0) > 0 ? pl.eko.bicim(pl.getConfig().getDouble("kurma-ucreti")) : ms.ham("menu.ucretsiz"))),
                t -> pl.istem.sor(p, "isim", isim -> {
                    if (!KlanSistemi.isimGecerli(isim)) {
                        ms.gonder(p, "isim-gecersiz");
                        return;
                    }
                    pl.istem.sor(p, "etiket", etiket -> pl.kur(p, isim, etiket));
                }));
        List<Klan> davet = pl.davetliOlduklari(p);
        m.koy(13, oge(davet.isEmpty() ? Material.BOOK : Material.WRITABLE_BOOK, ms.oge("menu.davetler", "sayi", davet.size()),
                ms.liste(davet.isEmpty() ? "menu.davetler-bos" : "menu.davetler-lore")), t -> {
            if (!davet.isEmpty()) liste(pl, p, davet, true);
        });
        List<Klan> acik = new ArrayList<>();
        for (Klan k : pl.veri.klanlar.values()) if (k.acik && k.uyeler.size() < pl.maxUye(k)) acik.add(k);
        m.koy(15, oge(Material.OAK_DOOR, ms.oge("menu.acik-klanlar", "sayi", acik.size()), ms.liste("menu.acik-klanlar-lore")),
                t -> liste(pl, p, acik, false));
        m.koy(22, oge(Material.DIAMOND, ms.oge("menu.siralama"), ms.liste("menu.siralama-lore")), t -> siralama(pl, p));
        m.dolgu();
        m.ac();
    }

    /** Davet edildigi ya da acik klanlar: tiklayinca katil. */
    static void liste(KlanSistemi pl, Player p, List<Klan> klanlar, boolean davet) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, null, 54, ms.c(davet ? "menu.davetler-baslik" : "menu.acik-baslik"));
        if (klanlar.isEmpty()) m.koy(22, oge(Material.BARRIER, ms.oge("menu.liste-bos"), null), null);
        for (int i = 0; i < klanlar.size() && i < 45; i++) {
            Klan k = klanlar.get(i);
            List<Component> lore = m.ozet(k);
            lore.addAll(ms.liste("menu.katil-lore"));
            m.koy(i, oge(k.afis(), k.etiketBileseni().append(Component.text(" " + k.isim, NamedTextColor.WHITE)), lore),
                    t -> pl.katil(p, k.id, davet));
        }
        m.cerceve(5, Material.BLACK_STAINED_GLASS_PANE);
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klansiz(pl, p));
        m.ac();
    }

    // ---------- klan merkezi ----------
    //  4 bilgi | 19 uyeler 21 depo 23 banka 25 ev | 29 seviye 31 ittifak 33 ayarlar | 40 siralama
    //  45 ayril  49 kapat  53 dagit

    static void klanMenu(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        UUID ben = p.getUniqueId();
        Klan.Uye u = k.uyeler.get(ben);
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.klan-baslik", "etiket", k.etiketBileseni(), "isim", k.isim));
        m.cerceve(0, Material.BLACK_STAINED_GLASS_PANE);
        m.cerceve(5, Material.BLACK_STAINED_GLASS_PANE);
        List<Component> bilgi = m.ozet(k);
        bilgi.add(Component.empty());
        bilgi.add(ms.oge("menu.senin-rutben", "rutbe", pl.rutbeAd(u.rutbe)));
        m.koy(4, oge(k.afis(), k.etiketBileseni().append(Component.text(" " + k.isim, NamedTextColor.WHITE)), bilgi), null);

        if (pl.kale.acikMi())
            m.koy(13, oge(Material.STONE_BRICKS, ms.oge("menu.kale"), ms.liste(k.kale == null ? "menu.kale-lore-yok" : "menu.kale-lore",
                    "durum", k.kale == null ? "" : pl.kale.durumYazi(k))), t -> kale(pl, p, k));
        m.koy(19, oge(Material.PLAYER_HEAD, ms.oge("menu.uyeler"), ms.liste("menu.uyeler-lore",
                "uye", k.uyeler.size(), "max", pl.maxUye(k), "cevrimici", pl.cevrimici(k).size())), t -> uyeler(pl, p, k));
        m.koy(21, oge(Material.ENDER_CHEST, ms.oge("menu.depo"), ms.liste(k.izinli(ben, Klan.Izin.DEPO_AL) ? "menu.depo-lore" : "menu.depo-lore-koyma",
                "boyut", pl.depoSatir(k) * 9)), t -> {
            if (t.isRightClick()) depoKaydi(pl, p, k);
            else pl.depoAc(p);
        });
        if (pl.eko.var())
            m.koy(23, oge(Material.GOLD_BLOCK, ms.oge("menu.banka", "para", pl.eko.bicim(k.banka)), ms.liste(k.izinli(ben, Klan.Izin.BANKA_CEK)
                    ? "menu.banka-lore" : "menu.banka-lore-yatir")), t -> {
                boolean cek = t.isRightClick();
                if (cek && !k.izinli(ben, Klan.Izin.BANKA_CEK)) {
                    ms.gonder(p, "izin-yok");
                    return;
                }
                pl.istem.sor(p, cek ? "banka-cek" : "banka-yatir", yazi -> {
                    try {
                        double d = Double.parseDouble(yazi.replace(".", "").replace(",", "."));
                        if (cek) pl.bankaCek(p, d);
                        else pl.bankaYatir(p, d);
                    } catch (NumberFormatException e) {
                        ms.gonder(p, "sayi-gecersiz");
                    }
                });
            });
        else m.koy(23, oge(Material.GOLD_NUGGET, ms.oge("menu.banka-yok"), ms.liste("menu.banka-yok-lore")), null);
        m.koy(25, oge(Material.RED_BED, ms.oge("menu.ev"), ms.liste(k.ev == null ? "menu.ev-lore-yok" : "menu.ev-lore",
                "dunya", k.ev == null || k.ev.getWorld() == null ? "-" : k.ev.getWorld().getName(),
                "x", k.ev == null ? 0 : k.ev.getBlockX(), "y", k.ev == null ? 0 : k.ev.getBlockY(), "z", k.ev == null ? 0 : k.ev.getBlockZ())), t -> {
            if (t == ClickType.SHIFT_RIGHT) {
                pl.evAyarla(p);
                klanMenu(pl, p, k);
            } else {
                p.closeInventory();
                pl.evIsinlan(p);
            }
        });
        m.koy(29, oge(Material.EXPERIENCE_BOTTLE, ms.oge("menu.seviye", "seviye", pl.seviye(k)), ms.liste("menu.seviye-lore")),
                t -> seviye(pl, p, k));
        m.koy(31, oge(Material.SHIELD, ms.oge("menu.ittifak"), ms.liste("menu.ittifak-lore",
                "muttefik", k.muttefikler.size(), "dusman", k.dusmanlar.size())), t -> ittifaklar(pl, p, k));
        m.koy(33, oge(Material.COMPARATOR, ms.oge("menu.ayarlar"), ms.liste("menu.ayarlar-lore")), t -> {
            if (k.izinli(ben, Klan.Izin.AYARLAR)) ayarlar(pl, p, k);
            else ms.gonder(p, "izin-yok");
        });
        m.koy(40, oge(Material.DIAMOND, ms.oge("menu.siralama"), ms.liste("menu.siralama-lore")), t -> siralama(pl, p));
        m.koy(45, oge(Material.IRON_DOOR, ms.oge("menu.ayril"), ms.liste("menu.ayril-lore")),
                t -> onay(pl, p, k, ms.c("menu.onay-ayril", "isim", k.isim), () -> pl.ayril(p), () -> klanMenu(pl, p, k)));
        m.koy(49, oge(Material.OAK_DOOR, ms.oge("menu.kapat"), null), t -> p.closeInventory());
        if (u.rutbe == Klan.Rutbe.LIDER)
            m.koy(53, oge(Material.TNT, ms.oge("menu.dagit"), ms.liste("menu.dagit-lore")),
                    t -> onay(pl, p, k, ms.c("menu.onay-dagit", "isim", k.isim), () -> pl.dagit(p), () -> klanMenu(pl, p, k)));
        m.dolgu();
        m.ac();
    }

    // ---------- kale ----------

    static void kale(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        boolean lider = k.uyeler.get(p.getUniqueId()).rutbe == Klan.Rutbe.LIDER;
        Menu m = new Menu(pl, p, k, 27, ms.c("menu.kale-baslik", "etiket", k.etiketBileseni()));
        var c = pl.getConfig();
        m.koy(4, oge(Material.BOOK, ms.oge("menu.kale-nasil"), ms.liste("menu.kale-nasil-lore",
                "can", c.getInt("kale.sancak-can", 20), "dakika", c.getInt("kale.baskin-dakika", 15),
                "gun", c.getInt("kale.dusme-gun", 3), "saat", c.getInt("kale.kalkan-saat", 24))), null);
        if (k.kale == null) {
            m.koy(13, oge(k.afis(), ms.oge("menu.kale-kur"), ms.liste("menu.kale-kur-lore", "boyut", pl.kale.boyut(k),
                    "spawn", c.getInt("kale.spawn-uzaklik", 500), "bosluk", c.getInt("kale.bosluk", 100))), t -> {
                p.closeInventory();
                pl.kale.kur(p);
            });
        } else {
            m.koy(11, oge(k.afis(), ms.oge("menu.kale-bilgi"), ms.liste("menu.kale-bilgi-lore", "durum", pl.kale.durumYazi(k),
                    "boyut", pl.kale.boyut(k), "x", k.kale.getBlockX(), "y", k.kale.getBlockY(), "z", k.kale.getBlockZ())), t -> {
                p.closeInventory();
                pl.kale.sinirGoster(p);
            });
            m.koy(13, oge(Material.GOLDEN_HELMET, ms.oge("menu.kale-yetki", "rutbe", pl.rutbeAd(k.kaleYetki)), ms.liste("menu.kale-yetki-lore")), t -> {
                pl.kale.yetkiDegistir(p, k);
                kale(pl, p, k);
            });
            if (lider) m.koy(15, oge(Material.BARRIER, ms.oge("menu.kale-kaldir"), ms.liste("menu.kale-kaldir-lore")), t -> pl.kale.kaldirSor(p));
        }
        m.koy(18, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        m.dolgu();
        m.ac();
    }

    // ---------- uyeler ----------

    static void uyeler(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.uyeler-baslik", "etiket", k.etiketBileseni()));
        List<Klan.Uye> l = k.siraliUyeler();
        for (int i = 0; i < l.size() && i < 45; i++) {
            Klan.Uye u = l.get(i);
            boolean on = Bukkit.getPlayer(u.id) != null;
            List<Component> lore = ms.liste("menu.uye-lore", "rutbe", pl.rutbeAd(u.rutbe),
                    "durum", on ? ms.c("menu.cevrimici") : ms.c("menu.son-gorulme", "zaman", m.once(u.sonGorulme)),
                    "katilma", tarih(u.katilma), "oldurme", u.oldurme, "olum", u.olum);
            boolean yonetebilir = !u.id.equals(p.getUniqueId()) && k.uyeler.get(p.getUniqueId()).rutbe.ustunde(u.rutbe)
                    && (k.izinli(p.getUniqueId(), Klan.Izin.AT) || k.izinli(p.getUniqueId(), Klan.Izin.RUTBE));
            if (yonetebilir) lore.addAll(ms.liste("menu.uye-yonet-lore"));
            m.koy(i, kafa(u.id, ms.oge(on ? "menu.uye-ad-on" : "menu.uye-ad-off", "oyuncu", u.ad), lore),
                    yonetebilir ? t -> uyeIslem(pl, p, k, u.id) : null);
        }
        m.cerceve(5, Material.BLACK_STAINED_GLASS_PANE);
        m.koy(45, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        if (k.izinli(p.getUniqueId(), Klan.Izin.DAVET))
            m.koy(49, oge(Material.WRITABLE_BOOK, ms.oge("menu.davet-et"), ms.liste("menu.davet-et-lore")),
                    t -> pl.istem.sor(p, "davet", ad -> pl.davetEt(p, ad.split("\\s+")[0])));
        m.ac();
    }

    static void uyeIslem(KlanSistemi pl, Player p, Klan k, UUID hedef) {
        Mesaj ms = pl.mesaj;
        Klan.Uye u = k.uyeler.get(hedef);
        if (u == null) {
            uyeler(pl, p, k);
            return;
        }
        Klan.Uye ben = k.uyeler.get(p.getUniqueId());
        Menu m = new Menu(pl, p, k, 27, ms.c("menu.uye-islem-baslik", "oyuncu", u.ad));
        m.koy(4, kafa(u.id, ms.oge("menu.uye-ad-on", "oyuncu", u.ad), ms.liste("menu.uye-islem-bilgi", "rutbe", pl.rutbeAd(u.rutbe))), null);
        boolean rutbeIzni = k.izinli(p.getUniqueId(), Klan.Izin.RUTBE);
        Klan.Rutbe ust = u.rutbe.bir_ust();
        if (rutbeIzni && ben.rutbe.ustunde(ust) && ust != u.rutbe)
            m.koy(11, oge(Material.LIME_DYE, ms.oge("menu.terfi", "rutbe", pl.rutbeAd(ust)), null), t -> {
                pl.rutbeDegistir(p, hedef, true);
                uyeIslem(pl, p, k, hedef);
            });
        if (rutbeIzni && u.rutbe != Klan.Rutbe.UYE)
            m.koy(13, oge(Material.ORANGE_DYE, ms.oge("menu.tenzil", "rutbe", pl.rutbeAd(u.rutbe.bir_alt())), null), t -> {
                pl.rutbeDegistir(p, hedef, false);
                uyeIslem(pl, p, k, hedef);
            });
        if (k.izinli(p.getUniqueId(), Klan.Izin.AT))
            m.koy(15, oge(Material.IRON_BOOTS, ms.oge("menu.at", "oyuncu", u.ad), null),
                    t -> onay(pl, p, k, ms.c("menu.onay-at", "oyuncu", u.ad), () -> {
                        pl.at(p, hedef);
                        uyeler(pl, p, k);
                    }, () -> uyeIslem(pl, p, k, hedef)));
        if (ben.rutbe == Klan.Rutbe.LIDER)
            m.koy(22, oge(Material.GOLDEN_HELMET, ms.oge("menu.devret", "oyuncu", u.ad), ms.liste("menu.devret-lore")),
                    t -> onay(pl, p, k, ms.c("menu.onay-devret", "oyuncu", u.ad), () -> {
                        pl.devret(p, hedef);
                        klanMenu(pl, p, k);
                    }, () -> uyeIslem(pl, p, k, hedef)));
        m.koy(18, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> uyeler(pl, p, k));
        m.dolgu();
        m.ac();
    }

    // ---------- onay ----------

    static void onay(KlanSistemi pl, Player p, Klan k, Component soru, Runnable evet, Runnable hayir) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 27, ms.c("menu.onay-baslik"));
        m.koy(13, oge(Material.PAPER, soru, null), null);
        m.koy(11, oge(Material.LIME_CONCRETE, ms.oge("menu.evet"), null), t -> {
            p.closeInventory();
            evet.run();
        });
        m.koy(15, oge(Material.RED_CONCRETE, ms.oge("menu.hayir"), null), t -> hayir.run());
        m.dolgu();
        m.ac();
    }

    // ---------- seviye ----------

    static void seviye(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 27, ms.c("menu.seviye-baslik"));
        int sev = pl.seviye(k);
        var l = pl.getConfig().getMapList("seviyeler");
        for (int i = 0; i < l.size() && i < 9; i++) {
            int s = i + 1;
            Material mt = s < sev ? Material.LIME_STAINED_GLASS : s == sev ? Material.EXPERIENCE_BOTTLE : Material.GRAY_STAINED_GLASS;
            ItemStack it = oge(mt, ms.oge(s <= sev ? "menu.sev-acik" : "menu.sev-kilitli", "seviye", s),
                    ms.liste("menu.sev-lore", "xp", Mesaj.sayi(pl.seviyeXp(s)), "uye", l.get(i).get("uye"),
                            "depo", (l.get(i).get("depo-satir") instanceof Number n ? n.intValue() : 3) * 9));
            it.setAmount(s);
            m.koy(9 + i, it, null);
        }
        m.koy(4, oge(Material.BOOK, ms.oge("menu.xp-nasil"), ms.liste("menu.xp-nasil-lore",
                "mob", pl.getConfig().getLong("xp.mob", 1), "oyuncu", pl.getConfig().getLong("xp.oyuncu", 10),
                "cevrimici", pl.getConfig().getLong("xp.cevrimici", 2), "dakika", pl.getConfig().getLong("xp.cevrimici-dakika", 10))), null);
        m.koy(22, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        m.dolgu();
        m.ac();
    }

    // ---------- ittifaklar ----------

    static void ittifaklar(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.ittifak-baslik"));
        boolean izin = k.izinli(p.getUniqueId(), Klan.Izin.ITTIFAK);
        m.koy(0, oge(Material.SHIELD, ms.oge("menu.muttefikler"), null), null);
        int i = 1;
        for (String id : k.muttefikler) {
            Klan o = pl.veri.klanlar.get(id);
            if (o == null || i > 17) continue;
            List<Component> lore = m.ozet(o);
            if (izin) lore.addAll(ms.liste("menu.muttefik-boz-lore"));
            m.koy(i++, oge(o.afis(), o.etiketBileseni().append(Component.text(" " + o.isim, NamedTextColor.WHITE)), lore),
                    izin ? t -> onay(pl, p, k, ms.c("menu.onay-ittifak-boz", "isim", o.isim), () -> pl.ittifakBoz(p, o.id), () -> ittifaklar(pl, p, k)) : null);
        }
        m.koy(27, oge(Material.NETHERITE_SWORD, ms.oge("menu.dusmanlar"), null), null);
        i = 28;
        for (String id : k.dusmanlar) {
            Klan o = pl.veri.klanlar.get(id);
            if (o == null || i > 44) continue;
            List<Component> lore = m.ozet(o);
            if (izin) lore.addAll(ms.liste("menu.baris-lore"));
            m.koy(i++, oge(o.afis(), o.etiketBileseni().append(Component.text(" " + o.isim, NamedTextColor.RED)), lore),
                    izin ? t -> {
                        pl.dusmanIlan(p, o.id);
                        ittifaklar(pl, p, k);
                    } : null);
        }
        m.cerceve(5, Material.BLACK_STAINED_GLASS_PANE);
        m.koy(45, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        if (izin) {
            m.koy(48, oge(Material.WHITE_BANNER, ms.oge("menu.ittifak-iste"), ms.liste("menu.ittifak-iste-lore")),
                    t -> pl.istem.sor(p, "ittifak", ad -> pl.ittifakIste(p, ad.split("\\s+")[0])));
            m.koy(50, oge(Material.TNT, ms.oge("menu.savas-ilan"), ms.liste("menu.savas-ilan-lore")),
                    t -> pl.istem.sor(p, "dusman", ad -> pl.dusmanIlan(p, ad.split("\\s+")[0])));
        }
        m.ac();
    }

    // ---------- ayarlar ----------

    static void ayarlar(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.ayarlar-baslik"));
        m.koy(4, oge(k.afis(), ms.oge("menu.renk-baslik"), ms.liste("menu.renk-lore")), null);
        for (int i = 0; i < Klan.RENKLER.size(); i++) {
            NamedTextColor r = Klan.RENKLER.get(i);
            Klan gecici = new Klan("x", k.etiket, 0);
            gecici.renk = r;
            ItemStack it = oge(gecici.yun(), Component.text("[" + k.etiket + "]", r).decoration(TextDecoration.BOLD, true),
                    ms.liste(r == k.renk ? "menu.renk-secili" : "menu.renk-sec"));
            if (r == k.renk) it.editMeta(meta -> meta.addEnchant(org.bukkit.enchantments.Enchantment.LURE, 1, true));
            m.koy(i < 8 ? 10 + i : 19 + i - 8, it, t -> {
                k.renk = r;
                k.kirli = true;
                for (Player o : pl.cevrimici(k)) pl.tabYenile(o);
                ayarlar(pl, p, k);
            });
        }
        m.koy(37, oge(k.dostAtesi ? Material.FLINT_AND_STEEL : Material.TOTEM_OF_UNDYING,
                ms.oge(k.dostAtesi ? "menu.dost-atesi-acik" : "menu.dost-atesi-kapali"), ms.liste("menu.dost-atesi-lore")), t -> {
            k.dostAtesi = !k.dostAtesi;
            k.kirli = true;
            pl.klanaDuyur(k, k.dostAtesi ? "dost-atesi-acildi" : "dost-atesi-kapandi", "oyuncu", p.getName());
            ayarlar(pl, p, k);
        });
        m.koy(39, oge(k.acik ? Material.OAK_DOOR : Material.IRON_DOOR, ms.oge(k.acik ? "menu.alim-acik" : "menu.alim-kapali"),
                ms.liste("menu.alim-lore")), t -> {
            k.acik = !k.acik;
            k.kirli = true;
            ayarlar(pl, p, k);
        });
        m.koy(41, oge(Material.OAK_SIGN, ms.oge("menu.aciklama"), ms.liste("menu.aciklama-lore", "aciklama",
                k.aciklama.isEmpty() ? "-" : k.aciklama)), t -> pl.istem.sor(p, "aciklama", yazi -> {
            k.aciklama = yazi.length() > 60 ? yazi.substring(0, 60) : yazi;
            k.kirli = true;
            ms.gonder(p, "aciklama-ayarlandi");
        }));
        if (k.uyeler.get(p.getUniqueId()).rutbe == Klan.Rutbe.LIDER)
            m.koy(43, oge(Material.GOLDEN_HELMET, ms.oge("menu.izinler"), ms.liste("menu.izinler-lore")), t -> izinler(pl, p, k));
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        m.dolgu();
        m.ac();
    }

    // ---------- rutbe izinleri (sadece lider) ----------

    static void izinler(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.izinler-baslik"));
        Klan.Rutbe[] rutbeler = {Klan.Rutbe.YARDIMCI, Klan.Rutbe.KIDEMLI, Klan.Rutbe.UYE};
        Material[] ikon = {Material.GOLDEN_HELMET, Material.IRON_HELMET, Material.LEATHER_HELMET};
        Klan.Izin[] izinler = Klan.Izin.values();
        for (int r = 0; r < 3; r++) {
            Klan.Rutbe rb = rutbeler[r];
            int satir = 1 + r;
            m.koy(satir * 9, oge(ikon[r], ms.oge("menu.izin-rutbe", "rutbe", pl.rutbeAd(rb)), null), null);
            for (int i = 0; i < izinler.length && i < 8; i++) {
                Klan.Izin iz = izinler[i];
                boolean var = k.izinler.get(rb).contains(iz);
                ItemStack it = oge(var ? iz.ikon : Material.GRAY_DYE, ms.oge(var ? "menu.izin-var" : "menu.izin-yok", "izin", ms.c(iz.anahtar())),
                        ms.liste("menu.izin-lore", "aciklama", ms.c(iz.anahtar() + "-aciklama")));
                if (var) it.editMeta(meta -> meta.addEnchant(org.bukkit.enchantments.Enchantment.LURE, 1, true));
                m.koy(satir * 9 + 1 + i, it, t -> {
                    if (!k.izinler.get(rb).remove(iz)) k.izinler.get(rb).add(iz);
                    k.kirli = true;
                    izinler(pl, p, k);
                });
            }
        }
        m.koy(4, oge(Material.KNOWLEDGE_BOOK, ms.oge("menu.izinler"), ms.liste("menu.izinler-ust-lore")), null);
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> ayarlar(pl, p, k));
        m.koy(53, oge(Material.WATER_BUCKET, ms.oge("menu.izin-sifirla"), null), t -> {
            k.varsayilanIzinler();
            k.kirli = true;
            izinler(pl, p, k);
        });
        m.dolgu();
        m.ac();
    }

    // ---------- siralama ----------

    static void siralama(KlanSistemi pl, Player p) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, null, 54, ms.c("menu.siralama-baslik"));
        List<Klan> l = new ArrayList<>(pl.veri.klanlar.values());
        l.sort(Comparator.comparingLong((Klan k) -> k.xp).thenComparingInt(k -> k.oldurme).reversed());
        int[] slot = {13, 21, 23, 29, 30, 31, 32, 33, 39, 40, 41};
        for (int i = 0; i < l.size() && i < slot.length; i++) {
            Klan k = l.get(i);
            ItemStack it = oge(k.afis(), ms.oge("menu.sira", "sira", i + 1).append(k.etiketBileseni()).append(Component.text(" " + k.isim, NamedTextColor.WHITE)), m.ozet(k));
            it.setAmount(i + 1);
            m.koy(slot[i], it, null);
        }
        Klan benim = pl.veri.klanOf(p.getUniqueId());
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> merkez(pl, p));
        if (benim != null) m.koy(4, oge(Material.NETHER_STAR, ms.oge("menu.senin-siran", "sira", l.indexOf(benim) + 1), null), null);
        m.dolgu();
        m.ac();
    }

    // ---------- depo kaydi ----------

    static void depoKaydi(KlanSistemi pl, Player p, Klan k) {
        Mesaj ms = pl.mesaj;
        Menu m = new Menu(pl, p, k, 54, ms.c("menu.kayit-baslik"));
        List<String> l = new ArrayList<>(k.depoKaydi);
        if (l.isEmpty()) m.koy(22, oge(Material.PAPER, ms.oge("menu.kayit-bos"), null), null);
        // her kagitta 10 satir
        for (int i = 0; i * 10 < l.size() && i < 6; i++) {
            List<Component> lore = new ArrayList<>();
            for (int j = i * 10; j < Math.min(l.size(), i * 10 + 10); j++)
                lore.add(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(l.get(j))
                        .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
            m.koy(19 + i, oge(Material.PAPER, ms.oge("menu.kayit-sayfa", "n", i + 1), lore), null);
        }
        m.koy(49, oge(Material.ARROW, ms.oge("menu.geri"), null), t -> klanMenu(pl, p, k));
        m.dolgu();
        m.ac();
    }

    // ---------- klan deposu: paylasilan gercek envanter ----------

    static final class DepoHolder implements InventoryHolder {
        final Klan klan;
        Inventory inv;

        DepoHolder(Klan klan) {
            this.klan = klan;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    // ---------- dinleyici ----------

    static final class Dinleyici implements Listener {
        private final KlanSistemi pl;

        Dinleyici(KlanSistemi pl) {
            this.pl = pl;
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void tikla(InventoryClickEvent e) {
            var ust = e.getView().getTopInventory();
            if (ust.getHolder() instanceof DepoHolder dh) {
                depoTikla(e, dh);
                return;
            }
            if (!(ust.getHolder() instanceof Menu m)) return;
            e.setCancelled(true);
            if (e.getClickedInventory() != ust || !(e.getWhoClicked() instanceof Player p)) return;
            Consumer<ClickType> a = m.eylem.get(e.getSlot());
            if (a == null) return;
            if (m.klan != null && pl.veri.klanOf(p.getUniqueId()) != m.klan) { // klandan atildi/dagildi
                p.closeInventory();
                return;
            }
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, .5f, 1.2f);
            a.accept(e.getClick());
        }

        @EventHandler(priority = EventPriority.HIGH)
        public void surukle(InventoryDragEvent e) {
            var ust = e.getView().getTopInventory();
            if (ust.getHolder() instanceof Menu) {
                e.setCancelled(true);
                return;
            }
            if (!(ust.getHolder() instanceof DepoHolder dh) || !(e.getWhoClicked() instanceof Player p)) return;
            if (pl.veri.klanOf(p.getUniqueId()) != dh.klan) {
                e.setCancelled(true);
                return;
            }
            int n = 0;
            for (var en : e.getNewItems().entrySet()) if (en.getKey() < ust.getSize()) n += en.getValue().getAmount();
            if (n > 0) kaydet(dh.klan, p, true, e.getOldCursor(), n);
        }

        /** Depodan alma izni yoksa alma hareketleri engellenir; her hareket kayda gecer. */
        private void depoTikla(InventoryClickEvent e, DepoHolder dh) {
            if (!(e.getWhoClicked() instanceof Player p)) return;
            Klan k = dh.klan;
            if (pl.veri.klanOf(p.getUniqueId()) != k) {
                e.setCancelled(true);
                p.closeInventory();
                return;
            }
            boolean ustte = e.getClickedInventory() == e.getView().getTopInventory();
            InventoryAction a = e.getAction();
            ItemStack simdiki = e.getCurrentItem(), imlec = e.getCursor();
            boolean aliyor = ustte && switch (a) {
                case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, MOVE_TO_OTHER_INVENTORY, SWAP_WITH_CURSOR,
                     HOTBAR_SWAP, HOTBAR_MOVE_AND_READD, DROP_ALL_SLOT, DROP_ONE_SLOT -> simdiki != null && !simdiki.getType().isAir();
                default -> false;
            } || a == InventoryAction.COLLECT_TO_CURSOR;
            if (aliyor && !k.izinli(p.getUniqueId(), Klan.Izin.DEPO_AL)) {
                e.setCancelled(true);
                p.sendActionBar(pl.mesaj.c("depo-alma-izni-yok"));
                return;
            }
            if (e.isCancelled()) return;
            if (ustte && simdiki != null && !simdiki.getType().isAir()) {
                int n = switch (a) {
                    case PICKUP_HALF -> (simdiki.getAmount() + 1) / 2;
                    case PICKUP_ONE, DROP_ONE_SLOT -> 1;
                    default -> simdiki.getAmount();
                };
                if (aliyor) kaydet(k, p, false, simdiki, n);
            }
            if (ustte && imlec != null && !imlec.getType().isAir()) {
                int n = switch (a) {
                    case PLACE_ONE -> 1;
                    case PLACE_ALL, SWAP_WITH_CURSOR, PLACE_SOME -> imlec.getAmount();
                    default -> 0;
                };
                if (n > 0) kaydet(k, p, true, imlec, n);
            }
            if (!ustte && a == InventoryAction.MOVE_TO_OTHER_INVENTORY && simdiki != null && !simdiki.getType().isAir())
                kaydet(k, p, true, simdiki, simdiki.getAmount());
            if (ustte && (a == InventoryAction.HOTBAR_SWAP || a == InventoryAction.HOTBAR_MOVE_AND_READD)) {
                ItemStack el = e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : null;
                if (el != null && !el.getType().isAir()) kaydet(k, p, true, el, el.getAmount());
            }
            dh.klan.kirli = true;
        }

        private void kaydet(Klan k, Player p, boolean koydu, ItemStack it, int n) {
            String saat = new SimpleDateFormat("dd.MM HH:mm").format(new Date());
            k.kayit("<dark_gray>" + saat + " <white>" + p.getName() + (koydu ? " <green>+" : " <red>-") + n
                    + " <gray><lang:" + it.translationKey() + ">");
        }

        @EventHandler
        public void kapat(InventoryCloseEvent e) {
            if (e.getInventory().getHolder() instanceof DepoHolder dh) pl.depoKapandi(dh.klan, e.getInventory());
        }
    }
}
