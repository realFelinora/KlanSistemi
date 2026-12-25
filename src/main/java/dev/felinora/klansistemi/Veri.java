package dev.felinora.klansistemi;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** klanlar/<id>.yml dosyalari ve oyuncu -> klan dizini. */
final class Veri {
    private final KlanSistemi pl;
    private final File klasor;
    final Map<String, Klan> klanlar = new LinkedHashMap<>();
    private final Map<UUID, Klan> oyuncu = new HashMap<>();
    private final Map<String, Klan> etiketler = new HashMap<>();

    Veri(KlanSistemi pl) {
        this.pl = pl;
        klasor = new File(pl.getDataFolder(), "klanlar");
        klasor.mkdirs();
        File[] dosyalar = klasor.listFiles((d, n) -> n.endsWith(".yml"));
        if (dosyalar != null) for (File f : dosyalar) {
            try {
                Klan k = oku(YamlConfiguration.loadConfiguration(f));
                if (k != null && !k.uyeler.isEmpty()) ekle(k);
            } catch (RuntimeException e) {
                pl.getLogger().warning(f.getName() + " okunamadi: " + e);
            }
        }
    }

    // ---------- dizin ----------

    void ekle(Klan k) {
        klanlar.put(k.id, k);
        etiketler.put(k.etiket.toLowerCase(Locale.ROOT), k);
        for (UUID u : k.uyeler.keySet()) oyuncu.put(u, k);
    }

    void uyeEkle(Klan k, UUID u) {
        oyuncu.put(u, k);
    }

    void uyeCikar(UUID u) {
        oyuncu.remove(u);
    }

    void etiketDegisti(String eski, Klan k) {
        etiketler.remove(eski.toLowerCase(Locale.ROOT));
        etiketler.put(k.etiket.toLowerCase(Locale.ROOT), k);
    }

    Klan klanOf(UUID u) {
        return oyuncu.get(u);
    }

    /** Isim ya da etiketle (buyuk/kucuk harf fark etmez). */
    Klan bul(String s) {
        Klan k = klanlar.get(s.toLowerCase(Locale.forLanguageTag("tr")));
        return k != null ? k : etiketler.get(s.toLowerCase(Locale.ROOT));
    }

    boolean etiketVar(String e) {
        return etiketler.containsKey(e.toLowerCase(Locale.ROOT));
    }

    void sil(Klan k) {
        klanlar.remove(k.id);
        etiketler.remove(k.etiket.toLowerCase(Locale.ROOT));
        for (UUID u : k.uyeler.keySet()) oyuncu.remove(u);
        for (Klan o : klanlar.values()) {
            if (o.muttefikler.remove(k.id) | o.dusmanlar.remove(k.id)) o.kirli = true;
        }
        new File(klasor, dosyaAdi(k.id)).delete();
    }

    private static String dosyaAdi(String id) {
        // Turkce harfler dosya adinda sorun cikarmasin
        StringBuilder b = new StringBuilder();
        for (char c : id.toCharArray()) b.append(Character.isLetterOrDigit(c) && c < 128 ? c : "_" + (int) c);
        return b + ".yml";
    }

    // ---------- yazma ----------

    void kaydet(Klan k) {
        if (k.depo != null) k.depoIcerik = k.depo.getContents();
        var y = new YamlConfiguration();
        y.set("isim", k.isim);
        y.set("etiket", k.etiket);
        y.set("renk", k.renk.toString());
        y.set("aciklama", k.aciklama);
        y.set("kurulus", k.kurulus);
        y.set("banka", k.banka);
        y.set("xp", k.xp);
        y.set("acik", k.acik);
        y.set("dost-atesi", k.dostAtesi);
        y.set("oldurme", k.oldurme);
        y.set("olum", k.olum);
        if (k.ev != null) y.set("ev", k.ev);
        if (k.kale != null) y.set("kale.yer", k.kale);
        y.set("kale.zaman", k.kaleZaman);
        y.set("kale.kalkan", k.kalkanBitis);
        y.set("kale.baskin", k.baskinBitis);
        y.set("kale.yetki", k.kaleYetki.name());
        y.set("muttefikler", new ArrayList<>(k.muttefikler));
        y.set("dusmanlar", new ArrayList<>(k.dusmanlar));
        for (var e : k.izinler.entrySet())
            y.set("izinler." + e.getKey().name(), e.getValue().stream().map(Enum::name).toList());
        for (Klan.Uye u : k.uyeler.values()) {
            String p = "uyeler." + u.id;
            y.set(p + ".ad", u.ad);
            y.set(p + ".rutbe", u.rutbe.name());
            y.set(p + ".katilma", u.katilma);
            y.set(p + ".son", u.sonGorulme);
            y.set(p + ".oldurme", u.oldurme);
            y.set(p + ".olum", u.olum);
        }
        y.set("depo", Arrays.asList(k.depoIcerik));
        y.set("depo-kaydi", new ArrayList<>(k.depoKaydi));
        try {
            y.save(new File(klasor, dosyaAdi(k.id)));
            k.kirli = false;
        } catch (IOException e) {
            pl.getLogger().warning(k.isim + " kaydedilemedi: " + e);
        }
    }

    void kirlileriKaydet() {
        for (Klan k : klanlar.values()) if (k.kirli) kaydet(k);
    }

    void hepsiniKaydet() {
        for (Klan k : klanlar.values()) kaydet(k);
    }

    // ---------- okuma ----------

    private Klan oku(YamlConfiguration y) {
        String isim = y.getString("isim"), etiket = y.getString("etiket");
        if (isim == null || etiket == null) return null;
        Klan k = new Klan(isim, etiket, y.getLong("kurulus", System.currentTimeMillis()));
        NamedTextColor r = NamedTextColor.NAMES.value(y.getString("renk", "gold"));
        if (r != null) k.renk = r;
        k.aciklama = y.getString("aciklama", "");
        k.banka = y.getDouble("banka");
        k.xp = y.getLong("xp");
        k.acik = y.getBoolean("acik");
        k.dostAtesi = y.getBoolean("dost-atesi");
        k.oldurme = y.getInt("oldurme");
        k.olum = y.getInt("olum");
        try {
            k.ev = y.getLocation("ev"); // dunya yoksa null/hata
        } catch (RuntimeException e) {
            k.ev = null;
        }
        try {
            k.kale = y.getLocation("kale.yer");
        } catch (RuntimeException e) {
            k.kale = null;
        }
        k.kaleZaman = y.getLong("kale.zaman");
        k.kalkanBitis = y.getLong("kale.kalkan");
        k.baskinBitis = y.getLong("kale.baskin");
        try {
            k.kaleYetki = Klan.Rutbe.valueOf(y.getString("kale.yetki", "LIDER"));
        } catch (IllegalArgumentException ignored) {
        }
        k.muttefikler.addAll(y.getStringList("muttefikler"));
        k.dusmanlar.addAll(y.getStringList("dusmanlar"));
        ConfigurationSection iz = y.getConfigurationSection("izinler");
        if (iz != null) for (String r2 : iz.getKeys(false)) {
            try {
                Klan.Rutbe rb = Klan.Rutbe.valueOf(r2);
                if (rb == Klan.Rutbe.LIDER) continue;
                EnumSet<Klan.Izin> s = EnumSet.noneOf(Klan.Izin.class);
                for (String i : iz.getStringList(r2)) {
                    try {
                        s.add(Klan.Izin.valueOf(i));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                k.izinler.put(rb, s);
            } catch (IllegalArgumentException ignored) {
            }
        }
        ConfigurationSection u = y.getConfigurationSection("uyeler");
        if (u != null) for (String id : u.getKeys(false)) {
            try {
                Klan.Uye m = new Klan.Uye(UUID.fromString(id), u.getString(id + ".ad", "?"),
                        Klan.Rutbe.valueOf(u.getString(id + ".rutbe", "UYE")), u.getLong(id + ".katilma"));
                m.sonGorulme = u.getLong(id + ".son", m.katilma);
                m.oldurme = u.getInt(id + ".oldurme");
                m.olum = u.getInt(id + ".olum");
                k.uyeler.put(m.id, m);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (k.lider() == null && !k.uyeler.isEmpty()) k.siraliUyeler().get(0).rutbe = Klan.Rutbe.LIDER;
        List<?> d = y.getList("depo", List.of());
        k.depoIcerik = new ItemStack[d.size()];
        for (int i = 0; i < d.size(); i++) if (d.get(i) instanceof ItemStack it) k.depoIcerik[i] = it;
        for (String s : y.getStringList("depo-kaydi")) k.depoKaydi.addLast(s);
        return k;
    }

    static Location evDunyasiVarMi(Location l) {
        return l == null || l.getWorld() == null ? null : l;
    }
}
