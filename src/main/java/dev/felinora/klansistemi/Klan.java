package dev.felinora.klansistemi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/** Bir klanin butun verisi. Degisiklikler ana thread'de yapilir, kirli bayragi ile kaydedilir. */
final class Klan {
    enum Rutbe {
        UYE, KIDEMLI, YARDIMCI, LIDER;

        boolean ustunde(Rutbe o) {
            return ordinal() > o.ordinal();
        }

        Rutbe bir_ust() {
            return values()[Math.min(ordinal() + 1, LIDER.ordinal())];
        }

        Rutbe bir_alt() {
            return values()[Math.max(ordinal() - 1, 0)];
        }

        String anahtar() {
            return "rutbe." + name().toLowerCase(Locale.ROOT);
        }
    }

    enum Izin {
        DAVET(Material.WRITABLE_BOOK), AT(Material.IRON_BOOTS), RUTBE(Material.GOLDEN_HELMET),
        DEPO_AL(Material.CHEST), BANKA_CEK(Material.GOLD_INGOT), EV_AYARLA(Material.RED_BED),
        ITTIFAK(Material.SHIELD), AYARLAR(Material.COMPARATOR);

        final Material ikon;

        Izin(Material ikon) {
            this.ikon = ikon;
        }

        String anahtar() {
            return "izin." + name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    static final class Uye {
        final UUID id;
        String ad;
        Rutbe rutbe;
        final long katilma;
        long sonGorulme;
        int oldurme, olum;

        Uye(UUID id, String ad, Rutbe rutbe, long katilma) {
            this.id = id;
            this.ad = ad;
            this.rutbe = rutbe;
            this.katilma = katilma;
            this.sonGorulme = katilma;
        }
    }

    /** Etiket rengi icin secilebilen 16 renk ve karsilik gelen yun/afis. */
    static final List<NamedTextColor> RENKLER = List.of(
            NamedTextColor.WHITE, NamedTextColor.GRAY, NamedTextColor.DARK_GRAY, NamedTextColor.BLACK,
            NamedTextColor.RED, NamedTextColor.DARK_RED, NamedTextColor.GOLD, NamedTextColor.YELLOW,
            NamedTextColor.GREEN, NamedTextColor.DARK_GREEN, NamedTextColor.AQUA, NamedTextColor.DARK_AQUA,
            NamedTextColor.BLUE, NamedTextColor.DARK_BLUE, NamedTextColor.LIGHT_PURPLE, NamedTextColor.DARK_PURPLE);
    private static final String[] BOYA = {"WHITE", "LIGHT_GRAY", "GRAY", "BLACK", "RED", "BROWN", "ORANGE", "YELLOW",
            "LIME", "GREEN", "LIGHT_BLUE", "CYAN", "BLUE", "BLUE", "MAGENTA", "PURPLE"};

    final String id;
    String isim;
    String etiket;
    NamedTextColor renk = NamedTextColor.GOLD;
    String aciklama = "";
    final long kurulus;
    final Map<UUID, Uye> uyeler = new LinkedHashMap<>();
    final EnumMap<Rutbe, EnumSet<Izin>> izinler = new EnumMap<>(Rutbe.class);
    final Set<String> muttefikler = new HashSet<>();
    final Set<String> dusmanlar = new HashSet<>();
    double banka;
    long xp;
    Location ev;
    Location kale;                        // sancagin blogu
    long kaleZaman, kalkanBitis, baskinBitis;
    Rutbe kaleYetki = Rutbe.LIDER;        // bu rutbe ve ustu oyundayken kale savasta acilir
    long sancakDonus;                     // kaydedilmez: kirilan sancagin geri dikilme ani
    boolean acik;
    boolean dostAtesi;
    int oldurme, olum;
    ItemStack[] depoIcerik = new ItemStack[0];
    final Deque<String> depoKaydi = new ArrayDeque<>();
    Inventory depo; // acikken canli envanter
    boolean kirli;

    Klan(String isim, String etiket, long kurulus) {
        this.id = isim.toLowerCase(Locale.forLanguageTag("tr"));
        this.isim = isim;
        this.etiket = etiket;
        this.kurulus = kurulus;
        varsayilanIzinler();
    }

    void varsayilanIzinler() {
        izinler.put(Rutbe.LIDER, EnumSet.allOf(Izin.class));
        izinler.put(Rutbe.YARDIMCI, EnumSet.of(Izin.DAVET, Izin.AT, Izin.RUTBE, Izin.DEPO_AL, Izin.BANKA_CEK, Izin.EV_AYARLA, Izin.ITTIFAK));
        izinler.put(Rutbe.KIDEMLI, EnumSet.of(Izin.DAVET, Izin.DEPO_AL));
        izinler.put(Rutbe.UYE, EnumSet.noneOf(Izin.class));
    }

    boolean izinli(UUID kim, Izin i) {
        Uye u = uyeler.get(kim);
        return u != null && (u.rutbe == Rutbe.LIDER || izinler.getOrDefault(u.rutbe, EnumSet.noneOf(Izin.class)).contains(i));
    }

    Uye lider() {
        for (Uye u : uyeler.values()) if (u.rutbe == Rutbe.LIDER) return u;
        return null;
    }

    Component etiketBileseni() {
        return Component.text("[" + etiket + "]", renk).decoration(TextDecoration.BOLD, true);
    }

    Material afis() {
        Material m = Material.matchMaterial(BOYA[Math.max(0, RENKLER.indexOf(renk))] + "_BANNER");
        return m == null ? Material.WHITE_BANNER : m;
    }

    Material yun() {
        Material m = Material.matchMaterial(BOYA[Math.max(0, RENKLER.indexOf(renk))] + "_WOOL");
        return m == null ? Material.WHITE_WOOL : m;
    }

    void kayit(String satir) {
        depoKaydi.addFirst(satir);
        while (depoKaydi.size() > 60) depoKaydi.removeLast();
        kirli = true;
    }

    List<Uye> siraliUyeler() {
        List<Uye> l = new ArrayList<>(uyeler.values());
        l.sort(Comparator.comparing((Uye u) -> u.rutbe).reversed().thenComparing(u -> u.ad.toLowerCase(Locale.ROOT)));
        return l;
    }
}
