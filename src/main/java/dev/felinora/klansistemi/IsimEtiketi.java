package dev.felinora.klansistemi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Kafa ustu etiket: her oyuncu baskalarini kendi gozunden gorur.
 * Isim rengi iliskiye gore (klan arkadasi yesil, muttefik mavi, dusman kirmizi), onunde klan etiketi.
 * Her izleyiciye ayri scoreboard verilir; baska bir eklentinin scoreboard'u olan oyunculara dokunulmaz.
 */
final class IsimEtiketi {
    private final KlanSistemi pl;
    private final Map<UUID, Scoreboard> tahtalar = new HashMap<>();
    private boolean bekliyor;

    IsimEtiketi(KlanSistemi pl) {
        this.pl = pl;
    }

    boolean acik() {
        return pl.getConfig().getBoolean("kafa-etiketi.acik", true);
    }

    /** Ayni tick icindeki birden cok degisikligi tek yenilemede toplar. */
    void yenile() {
        if (bekliyor || !acik()) return;
        bekliyor = true;
        Bukkit.getScheduler().runTask(pl, () -> {
            bekliyor = false;
            hepsi();
        });
    }

    void cikti(Player p) {
        tahtalar.remove(p.getUniqueId());
        yenile();
    }

    void kapat() {
        var ana = Bukkit.getScoreboardManager().getMainScoreboard();
        for (var e : tahtalar.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && p.getScoreboard() == e.getValue()) p.setScoreboard(ana);
        }
        tahtalar.clear();
    }

    private Scoreboard tahta(Player izleyen) {
        Scoreboard bizim = tahtalar.get(izleyen.getUniqueId());
        Scoreboard simdiki = izleyen.getScoreboard();
        var ana = Bukkit.getScoreboardManager().getMainScoreboard();
        if (bizim != null && simdiki == bizim) return bizim;
        if (simdiki != ana && simdiki != bizim) return null; // baska eklentinin tahtasi
        bizim = Bukkit.getScoreboardManager().getNewScoreboard();
        tahtalar.put(izleyen.getUniqueId(), bizim);
        izleyen.setScoreboard(bizim);
        return bizim;
    }

    private void hepsi() {
        if (!acik()) return;
        var oyuncular = Bukkit.getOnlinePlayers();
        for (Player izleyen : oyuncular) {
            Scoreboard s = tahta(izleyen);
            if (s == null) continue;
            Klan ik = pl.veri.klanOf(izleyen.getUniqueId());
            for (Team t : s.getTeams()) if (t.getName().startsWith("ks_")) t.unregister();
            for (Player hedef : oyuncular) {
                Klan hk = pl.veri.klanOf(hedef.getUniqueId());
                NamedTextColor renk = renk(ik, hk, izleyen.equals(hedef));
                if (hk == null && renk == null) continue;
                Team t = s.registerNewTeam(takimAdi(hedef));
                if (hk != null) t.prefix(hk.etiketBileseni().append(Component.space()));
                if (renk != null) t.color(renk);
                t.addEntry(hedef.getName());
            }
        }
    }

    private NamedTextColor renk(Klan izleyen, Klan hedef, boolean kendisi) {
        var c = pl.getConfig();
        if (hedef == null) return null;
        if (kendisi || izleyen == hedef) return renkOku(c.getString("kafa-etiketi.renk-klan"), NamedTextColor.GREEN);
        if (izleyen == null) return renkOku(c.getString("kafa-etiketi.renk-notr"), NamedTextColor.WHITE);
        if (izleyen.dusmanlar.contains(hedef.id) || hedef.dusmanlar.contains(izleyen.id))
            return renkOku(c.getString("kafa-etiketi.renk-dusman"), NamedTextColor.RED);
        if (izleyen.muttefikler.contains(hedef.id)) return renkOku(c.getString("kafa-etiketi.renk-muttefik"), NamedTextColor.AQUA);
        return renkOku(c.getString("kafa-etiketi.renk-notr"), NamedTextColor.WHITE);
    }

    private static NamedTextColor renkOku(String s, NamedTextColor v) {
        if (s == null) return v;
        NamedTextColor r = NamedTextColor.NAMES.value(s.toLowerCase(java.util.Locale.ROOT));
        return r == null ? v : r;
    }

    private static String takimAdi(Player p) {
        String u = p.getUniqueId().toString().replace("-", "");
        return "ks_" + u.substring(0, 13); // 16 karakter siniri
    }
}
