package dev.felinora.klansistemi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.OfflinePlayer;

/**
 * %klan_etiket% (renkli, bos olabilir), %klan_etiket_bosluklu% (sonunda bosluk), %klan_etiket_duz%,
 * %klan_isim%, %klan_rutbe%, %klan_seviye%, %klan_uye%, %klan_cevrimici%, %klan_oldurme%, %klan_banka%
 */
final class PapiGenisleme extends PlaceholderExpansion {
    private final KlanSistemi pl;

    PapiGenisleme(KlanSistemi pl) {
        this.pl = pl;
    }

    @Override public String getIdentifier() { return "klan"; }
    @Override public String getAuthor() { return "realFelinora"; }
    @Override public String getVersion() { return pl.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer p, String param) {
        if (p == null) return "";
        Klan k = pl.veri.klanOf(p.getUniqueId());
        if (k == null) return switch (param) {
            case "isim", "etiket", "etiket_bosluklu", "etiket_duz", "rutbe" -> "";
            default -> "0";
        };
        return switch (param) {
            case "etiket" -> LegacyComponentSerializer.legacySection().serialize(k.etiketBileseni());
            case "etiket_bosluklu" -> LegacyComponentSerializer.legacySection().serialize(k.etiketBileseni()) + " ";
            case "etiket_duz" -> k.etiket;
            case "isim" -> k.isim;
            case "rutbe" -> pl.rutbeAd(k.uyeler.get(p.getUniqueId()).rutbe);
            case "seviye" -> "" + pl.seviye(k);
            case "uye" -> "" + k.uyeler.size();
            case "cevrimici" -> "" + pl.cevrimici(k).size();
            case "oldurme" -> "" + k.oldurme;
            case "banka" -> pl.eko.bicim(k.banka);
            default -> null;
        };
    }
}
