package dev.felinora.klansistemi;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

/** Vault varsa para; yoksa eklenti sadece esya odulleriyle calisir. */
final class Ekonomi {
    private Object eko; // Economy; Vault yoksa sinif yuklenmesin diye Object

    void kur() {
        eko = null;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return;
        try {
            var r = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (r != null) eko = r.getProvider();
        } catch (NoClassDefFoundError ignored) {
        }
    }

    boolean var() {
        return eko != null;
    }

    private Economy e() {
        return (Economy) eko;
    }

    double bakiye(OfflinePlayer p) {
        return var() ? e().getBalance(p) : 0;
    }

    boolean cek(OfflinePlayer p, double m) {
        return m <= 0 || var() && e().withdrawPlayer(p, m).transactionSuccess();
    }

    void yatir(OfflinePlayer p, double m) {
        if (m > 0 && var()) e().depositPlayer(p, m);
    }

    String bicim(double m) {
        if (var()) {
            try {
                return e().format(m);
            } catch (RuntimeException ignored) {
            }
        }
        return Mesaj.sayi(Math.round(m));
    }
}
