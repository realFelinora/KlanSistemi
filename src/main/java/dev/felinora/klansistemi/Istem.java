package dev.felinora.klansistemi;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** "Sohbete yaz" istemi: menu butonlarindan isim, etiket, miktar vb. almak icin. Mesaj herkese gitmez. */
final class Istem implements Listener {
    private static final Set<String> IPTAL = Set.of("iptal", "vazgec", "vazgeç", "cancel");
    private record Bekleyen(int jeton, Consumer<String> sonra) {}

    private final KlanSistemi pl;
    private final Map<UUID, Bekleyen> bekleyen = new ConcurrentHashMap<>();
    private final AtomicInteger sayac = new AtomicInteger();

    Istem(KlanSistemi pl) {
        this.pl = pl;
    }

    /** anahtar: mesajlar.yml'de istem.<anahtar>.baslik / .alt / .mesaj */
    void sor(Player p, String anahtar, Consumer<String> sonra) {
        p.closeInventory();
        int jeton = sayac.incrementAndGet();
        bekleyen.put(p.getUniqueId(), new Bekleyen(jeton, sonra));
        p.sendMessage(pl.mesaj.c("cizgi"));
        p.sendMessage(pl.mesaj.c("istem." + anahtar + ".mesaj"));
        p.sendMessage(pl.mesaj.c("istem.iptal-ipucu"));
        p.sendMessage(pl.mesaj.c("cizgi"));
        p.showTitle(Title.title(pl.mesaj.c("istem." + anahtar + ".baslik"), pl.mesaj.c("istem." + anahtar + ".alt"),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(60), Duration.ofMillis(250))));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, .7f, 1.4f);
        pl.getServer().getScheduler().runTaskLater(pl, () -> {
            Bekleyen b = bekleyen.get(p.getUniqueId());
            if (b != null && b.jeton() == jeton && bekleyen.remove(p.getUniqueId(), b) && p.isOnline()) {
                p.clearTitle();
                pl.mesaj.gonder(p, "istem-sure-doldu");
            }
        }, 60 * 20L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void sohbet(AsyncChatEvent e) {
        Player p = e.getPlayer();
        Bekleyen b = bekleyen.remove(p.getUniqueId());
        if (b == null) return;
        e.setCancelled(true);
        String yazi = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        pl.getServer().getScheduler().runTask(pl, () -> {
            if (!p.isOnline()) return;
            p.clearTitle();
            if (yazi.isEmpty() || IPTAL.contains(yazi.toLowerCase(Locale.ROOT))) {
                pl.mesaj.gonder(p, "istem-iptal");
                return;
            }
            b.sonra().accept(yazi);
        });
    }

    @EventHandler
    public void cikis(PlayerQuitEvent e) {
        bekleyen.remove(e.getPlayer().getUniqueId());
    }
}
