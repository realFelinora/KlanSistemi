package dev.felinora.klansistemi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.*;

/** /klan [alt komut], /kc <mesaj> (klan sohbeti), /ic <mesaj> (ittifak sohbeti). */
final class Komut implements TabExecutor {
    private final KlanSistemi pl;

    Komut(KlanSistemi pl) {
        this.pl = pl;
    }

    @Override
    public boolean onCommand(CommandSender c, Command k, String l, String[] a) {
        Mesaj ms = pl.mesaj;
        if (k.getName().equals("kc") || k.getName().equals("ic")) {
            if (!(c instanceof Player p)) return true;
            if (a.length == 0) {
                if (k.getName().equals("kc")) klanSohbetiDegistir(p);
                else ms.gonder(p, "ic-kullanim");
                return true;
            }
            if (k.getName().equals("kc")) pl.klanSohbet(p, String.join(" ", a));
            else pl.ittifakSohbet(p, String.join(" ", a));
            return true;
        }
        if (a.length == 0) {
            if (c instanceof Player p) Menu.merkez(pl, p);
            else yardim(c);
            return true;
        }
        String alt = a[0].toLowerCase(Locale.forLanguageTag("tr"));
        // yonetici komutlari konsoldan da calisir
        if (alt.equals("yenile") || alt.equals("reload")) {
            if (!c.hasPermission("klansistemi.yonetici")) ms.gonder(c, "izin-yok");
            else {
                pl.reloadConfig();
                pl.mesaj.yukle();
                pl.eko.kur();
                ms.gonder(c, "yenilendi");
            }
            return true;
        }
        if ((alt.equals("xp") && a.length == 2) || alt.equals("bagis") || alt.equals("bağış") || alt.equals("bagış") || alt.equals("donate")) {
            if (!(c instanceof Player p)) ms.gonder(c, "xp-kullanim");
            else if (a.length < 2) ms.gonder(p, "bagis-kullanim");
            else pl.xpBagisla(p, a[1]);
            return true;
        }
        if (alt.equals("xp")) {
            if (!c.hasPermission("klansistemi.yonetici")) ms.gonder(c, "bagis-kullanim");
            else if (a.length < 3) ms.gonder(c, "xp-kullanim");
            else {
                Klan kl = pl.veri.bul(a[1]);
                // 300 = ekle, -300 = geri cek, sifirla = 0
                boolean sifir = a[2].equalsIgnoreCase("sifirla") || a[2].equalsIgnoreCase("sıfırla");
                long m;
                try {
                    m = sifir ? 0 : Long.parseLong(a[2]);
                } catch (NumberFormatException e) {
                    m = Long.MIN_VALUE;
                }
                if (kl == null) ms.gonder(c, "klan-yok");
                else if (m == Long.MIN_VALUE || (m == 0 && !sifir)) ms.gonder(c, "sayi-gecersiz");
                else if (m > 0) {
                    pl.xpEkle(kl, m);
                    ms.gonder(c, "xp-verildi", "isim", kl.isim, "xp", m, "toplam", kl.xp);
                } else {
                    kl.xp = sifir ? 0 : Math.max(0, kl.xp + m);
                    kl.kirli = true;
                    pl.depoBoyutla(kl);
                    ms.gonder(c, "xp-cekildi", "isim", kl.isim, "toplam", kl.xp, "seviye", pl.seviye(kl));
                }
            }
            return true;
        }
        if (alt.equals("bilgi") || alt.equals("info")) {
            Klan kl = a.length > 1 ? pl.veri.bul(a[1]) : c instanceof Player p ? pl.veri.klanOf(p.getUniqueId()) : null;
            if (kl == null) {
                ms.gonder(c, "klan-yok");
                return true;
            }
            bilgi(c, kl);
            return true;
        }
        if (!(c instanceof Player p)) {
            yardim(c);
            return true;
        }
        switch (alt) {
            case "kur", "create" -> {
                if (a.length < 3) ms.gonder(p, "kur-kullanim");
                else pl.kur(p, a[1], a[2]);
            }
            case "davet", "invite" -> {
                if (a.length < 2) ms.gonder(p, "davet-kullanim");
                else pl.davetEt(p, a[1]);
            }
            case "katil", "katıl", "join" -> {
                if (a.length < 2) Menu.klansiz(pl, p);
                else {
                    Klan kl = pl.veri.bul(a[1]);
                    if (kl == null) ms.gonder(p, "klan-yok");
                    else pl.katil(p, kl.id, false);
                }
            }
            case "ayril", "ayrıl", "leave" -> {
                Klan kl = pl.veri.klanOf(p.getUniqueId());
                if (kl == null) ms.gonder(p, "klanin-yok");
                else Menu.onay(pl, p, kl, ms.c("menu.onay-ayril", "isim", kl.isim), () -> pl.ayril(p), p::closeInventory);
            }
            case "dagit", "dağıt", "disband" -> {
                Klan kl = pl.veri.klanOf(p.getUniqueId());
                if (kl == null) ms.gonder(p, "klanin-yok");
                else Menu.onay(pl, p, kl, ms.c("menu.onay-dagit", "isim", kl.isim), () -> pl.dagit(p), p::closeInventory);
            }
            case "at", "kick" -> uyeKomut(p, a, (kl, id) -> pl.at(p, id));
            case "terfi", "promote" -> uyeKomut(p, a, (kl, id) -> pl.rutbeDegistir(p, id, true));
            case "tenzil", "demote" -> uyeKomut(p, a, (kl, id) -> pl.rutbeDegistir(p, id, false));
            case "devret", "transfer" -> uyeKomut(p, a, (kl, id) ->
                    Menu.onay(pl, p, kl, ms.c("menu.onay-devret", "oyuncu", kl.uyeler.get(id).ad), () -> pl.devret(p, id), p::closeInventory));
            case "uyeler", "üyeler", "members" -> {
                Klan kl = pl.veri.klanOf(p.getUniqueId());
                if (kl == null) ms.gonder(p, "klanin-yok");
                else Menu.uyeler(pl, p, kl);
            }
            case "ev", "home" -> pl.evIsinlan(p);
            case "evayarla", "sethome" -> pl.evAyarla(p);
            case "depo", "chest" -> pl.depoAc(p);
            case "banka", "bank" -> {
                if (a.length < 3) {
                    Klan kl = pl.veri.klanOf(p.getUniqueId());
                    if (kl == null) ms.gonder(p, "klanin-yok");
                    else ms.gonder(p, "banka-bakiye", "para", pl.eko.bicim(kl.banka));
                    return true;
                }
                double m;
                try {
                    m = Double.parseDouble(a[2].replace(",", "."));
                } catch (NumberFormatException e) {
                    ms.gonder(p, "sayi-gecersiz");
                    return true;
                }
                if (a[1].equalsIgnoreCase("cek") || a[1].equalsIgnoreCase("çek") || a[1].equalsIgnoreCase("withdraw")) pl.bankaCek(p, m);
                else pl.bankaYatir(p, m);
            }
            case "sohbet", "chat" -> klanSohbetiDegistir(p);
            case "ittifak", "ally" -> {
                if (a.length < 2) ms.gonder(p, "ittifak-kullanim");
                else if (a.length > 2 && (a[1].equalsIgnoreCase("boz") || a[1].equalsIgnoreCase("break"))) pl.ittifakBoz(p, a[2]);
                else pl.ittifakIste(p, a[1]);
            }
            case "dusman", "düşman", "enemy", "savas", "savaş" -> {
                if (a.length < 2) ms.gonder(p, "dusman-kullanim");
                else pl.dusmanIlan(p, a[1]);
            }
            case "kale", "castle", "claim" -> {
                Klan kl = pl.veri.klanOf(p.getUniqueId());
                String is = a.length > 1 ? a[1].toLowerCase(Locale.forLanguageTag("tr")) : "";
                if (kl == null) ms.gonder(p, "klanin-yok");
                else if (!pl.kale.acikMi()) ms.gonder(p, "kale-kapali");
                else switch (is) {
                    case "kur" -> pl.kale.kur(p);
                    case "sinir", "sınır" -> pl.kale.sinirGoster(p);
                    case "kaldir", "kaldır" -> pl.kale.kaldirSor(p);
                    default -> Menu.kale(pl, p, kl);
                }
            }
            case "top", "sirala", "sıralama", "siralama" -> Menu.siralama(pl, p);
            case "menu", "menü" -> Menu.merkez(pl, p);
            default -> yardim(p);
        }
        return true;
    }

    private interface UyeIslem {
        void yap(Klan k, UUID id);
    }

    private void uyeKomut(Player p, String[] a, UyeIslem islem) {
        Klan kl = pl.veri.klanOf(p.getUniqueId());
        if (kl == null) {
            pl.mesaj.gonder(p, "klanin-yok");
            return;
        }
        if (a.length < 2) {
            Menu.uyeler(pl, p, kl);
            return;
        }
        for (Klan.Uye u : kl.uyeler.values())
            if (u.ad.equalsIgnoreCase(a[1])) {
                if (u.id.equals(p.getUniqueId())) pl.mesaj.gonder(p, "kendine-olmaz");
                else islem.yap(kl, u.id);
                return;
            }
        pl.mesaj.gonder(p, "uye-degil", "oyuncu", a[1]);
    }

    private void klanSohbetiDegistir(Player p) {
        if (pl.veri.klanOf(p.getUniqueId()) == null) {
            pl.mesaj.gonder(p, "klanin-yok");
            return;
        }
        boolean acik = !pl.klanSohbeti.remove(p.getUniqueId());
        if (acik) pl.klanSohbeti.add(p.getUniqueId());
        pl.mesaj.gonder(p, acik ? "kc-acik" : "kc-kapali");
    }

    private void bilgi(CommandSender c, Klan k) {
        c.sendMessage(pl.mesaj.c("cizgi"));
        c.sendMessage(k.etiketBileseni().append(Component.text(" " + k.isim, NamedTextColor.WHITE)));
        Klan.Uye lider = k.lider();
        for (var s : pl.mesaj.liste("bilgi", "lider", lider == null ? "?" : lider.ad, "seviye", pl.seviye(k),
                "uye", k.uyeler.size(), "max", pl.maxUye(k), "cevrimici", pl.cevrimici(k).size(),
                "oldurme", k.oldurme, "olum", k.olum, "aciklama", k.aciklama.isEmpty() ? "-" : k.aciklama,
                "muttefik", k.muttefikler.isEmpty() ? "-" : String.join(", ", k.muttefikler.stream().map(id ->
                        pl.veri.klanlar.containsKey(id) ? pl.veri.klanlar.get(id).isim : id).toList())))
            c.sendMessage(s);
        c.sendMessage(pl.mesaj.c("cizgi"));
    }

    private void yardim(CommandSender c) {
        for (var s : pl.mesaj.liste("yardim")) c.sendMessage(s);
        if (c.hasPermission("klansistemi.yonetici")) for (var s : pl.mesaj.liste("yardim-yonetici")) c.sendMessage(s);
    }

    @Override
    public List<String> onTabComplete(CommandSender c, Command k, String l, String[] a) {
        if (!k.getName().equals("klan")) return List.of();
        List<String> o = new ArrayList<>();
        Klan benim = c instanceof Player p ? pl.veri.klanOf(p.getUniqueId()) : null;
        if (a.length == 1) {
            if (benim == null) o.addAll(List.of("kur", "katil", "bilgi", "top"));
            else o.addAll(List.of("davet", "uyeler", "at", "terfi", "tenzil", "devret", "ev", "evayarla", "depo",
                    "banka", "sohbet", "ittifak", "dusman", "kale", "bilgi", "top", "ayril", "dagit"));
            o.add("xp");
            if (c.hasPermission("klansistemi.yonetici")) o.add("yenile");
        } else if (a.length == 2) {
            switch (a[0].toLowerCase(Locale.ROOT)) {
                case "davet", "invite" -> {
                    for (Player p : Bukkit.getOnlinePlayers()) if (pl.veri.klanOf(p.getUniqueId()) == null) o.add(p.getName());
                }
                case "at", "terfi", "tenzil", "devret", "kick", "promote", "demote", "transfer" -> {
                    if (benim != null) for (Klan.Uye u : benim.uyeler.values()) o.add(u.ad);
                }
                case "katil", "bilgi", "ittifak", "dusman", "info", "join", "ally", "enemy" -> {
                    for (Klan kl : pl.veri.klanlar.values()) if (kl != benim) o.add(kl.isim);
                    if (a[0].equalsIgnoreCase("ittifak")) o.add("boz");
                }
                case "kale" -> o.addAll(List.of("kur", "sinir", "kaldir"));
                case "banka", "bank" -> o.addAll(List.of("yatir", "cek"));
                default -> {
                }
            }
        } else if (a.length == 3 && a[0].equalsIgnoreCase("ittifak") && a[1].equalsIgnoreCase("boz") && benim != null) {
            for (String id : benim.muttefikler) if (pl.veri.klanlar.containsKey(id)) o.add(pl.veri.klanlar.get(id).isim);
        }
        String son = a[a.length - 1].toLowerCase(Locale.forLanguageTag("tr"));
        o.removeIf(x -> !x.toLowerCase(Locale.forLanguageTag("tr")).startsWith(son));
        return o;
    }
}
