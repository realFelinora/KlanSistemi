package dev.felinora.klansistemi;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** mesajlar.yml: MiniMessage. Yer tutucu degerleri String ya da Component olabilir. */
final class Mesaj {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final NumberFormat SAYI = NumberFormat.getIntegerInstance(Locale.forLanguageTag("tr"));
    private final JavaPlugin plugin;
    private YamlConfiguration dil = new YamlConfiguration();
    private YamlConfiguration yedek = new YamlConfiguration();

    Mesaj(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    void yukle() {
        File f = new File(plugin.getDataFolder(), "mesajlar.yml");
        if (!f.exists()) plugin.saveResource("mesajlar.yml", false);
        dil = YamlConfiguration.loadConfiguration(f);
        var in = plugin.getResource("mesajlar.yml");
        if (in != null) yedek = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    static String sayi(long n) {
        synchronized (SAYI) {
            return SAYI.format(n);
        }
    }

    String ham(String k) {
        String s = dil.getString(k);
        return s != null ? s : yedek.getString(k, k);
    }

    private static TagResolver yer(Object... kv) {
        var b = TagResolver.builder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String ad = (String) kv[i];
            Object v = kv[i + 1];
            if (v instanceof ComponentLike c) b.resolver(Placeholder.component(ad, c));
            else b.resolver(Placeholder.unparsed(ad, v == null ? "" : String.valueOf(v)));
        }
        return b.build();
    }

    Component c(String k, Object... kv) {
        return MM.deserialize(ham(k), yer(kv));
    }

    /** Esya adi/aciklamasi: italik kapali. */
    Component oge(String k, Object... kv) {
        return c(k, kv).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    List<Component> liste(String k, Object... kv) {
        List<String> satirlar = dil.isList(k) ? dil.getStringList(k) : yedek.getStringList(k);
        List<Component> l = new ArrayList<>();
        TagResolver r = yer(kv);
        for (String s : satirlar) l.add(MM.deserialize(s, r).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE));
        return l;
    }

    void gonder(CommandSender s, String k, Object... kv) {
        s.sendMessage(c("onek").append(c(k, kv)));
    }
}
