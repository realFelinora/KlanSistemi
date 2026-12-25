# KlanSistemi

Paper sunucuları için **Türkçe, menülü klan eklentisi**.
Rütbeler ve yetkiler, ortak depo ve depo kaydı, klan bankası, klan evi, seviyeler, ittifak ve savaş. Her şey `/klan` menüsünden yönetilir.
**Klan kalesi ve baskın:** her klan tek bir kale kurar, savaşta sancağı kıran kazanır. Sınırsız chunk sahiplenme yok, harita herkese açık kalır.

**⬇️ İndir:** [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/clans-klansistemi) · [GitHub Releases](../../releases)

<p>
  <img src="docs/savas.jpg" alt="Savaş ilanı" height="260">
  <img src="docs/seviye.jpg" alt="Seviye atlama" height="260">
</p>
<p>
  <img src="docs/dost.jpg" alt="Klan arkadaşı yeşil görünür" height="240">
  <img src="docs/dusman.jpg" alt="Düşman kırmızı görünür" height="240">
  <img src="docs/depo-kaydi.jpg" alt="Depo kaydı" height="240">
</p>

## Özellikler
- **Her şey menüden:** `/klan` yaz. Klansız oyuncular için ayrı bir menü var: klan kur, gelen davetler, açık klanlar
- **Kafa üstü etiket:** isminin önünde `[ETİKET]` yazar, isim rengi bakan kişiye göre değişir: klan arkadaşın **yeşil**, müttefikin **mavi**, düşmanın **kırmızı**
- **Rütbeler:** Lider, Yardımcı, Kıdemli, Üye. Lider, her rütbenin ne yapabileceğini menüden açıp kapatır (davet, atma, rütbe, depodan alma, bankadan çekme, ev ayarlama, ittifak, ayarlar)
- **Tıklanabilir davet:** davet edilen oyuncuya sohbette **[KATIL]** / **[REDDET]** butonları gelir
- **Ortak depo:** klan seviyesine göre büyür (1-6 satır). Herkes koyabilir, almak yetkiye bağlı
- **Depo kaydı:** kim ne koydu, ne aldı, saatiyle görünür (menüde depo butonuna sağ tık)
- **Klan bankası:** Vault + bir ekonomi eklentisi (EssentialsX vb.) varsa açılır, yoksa gizlenir
- **Klan evi:** `/klan ev` ile 3 saniyelik bekleme; kıpırdarsan ya da hasar alırsan iptal olur
- **Seviyeler:** klan XP'si mob ve oyuncu öldürerek, çevrimiçi kalarak ve **XP bağışıyla** kazanılır. Seviye atlayınca üye sınırı ve depo büyür, üyelerin etrafında parçacık efekti ve havai fişek çıkar
- **XP bağışı:** `/klan xp 300` kendi XP puanından klana bağışlar. Lider `/klan xp -300` ile geri çekebilir
- **İttifak:** iki klan da isteyince kurulur (en fazla 3). Müttefikler birbirine vuramaz, `/ic` ile ortak sohbet
- **Savaş:** düşman ilan edince iki klana sinematik oynar: ekran kararır, şimşek çakar, **⚔ SAVAŞ! ⚔** yazısı ve 10 saniyelik bossbar. Düşman öldürmek **2 kat** klan XP verir
- **Klan kalesi:** lider bir sancak diker, çevresi (24x24'ten 48x48'e, klan seviyesiyle büyür) korunur. Klan başına tek kale, spawn'a en az 500, diğer kalelere en az 100 blok uzakta; kalenin içinden yürümek serbest
- **Baskın:** savaştaki düşman, kalenin lideri (ya da liderin seçtiği rütbe) oyundayken blok kırabilir, sandık açabilir, TNT patlatabilir. Baskın başladıktan sonra lider çıksa da kale 15 dakika açık kalır
- **Sancak:** 20 vuruşta kırılır, kıran klan savaşı kazanır: klan XP'si ve bankadan pay. Kaybeden 24 saat kalkan alır. Savunanlar 3 gün girmezse koruma düşer
- **Dost ateşi kapalı:** klan arkadaşına kılıç, ok ve zararlı iksirle vuramazsın (klan ayarından açılabilir)
- **Klan sohbeti:** `/kc mesaj`, ya da sadece `/kc` yazıp sohbeti klan moduna al
- **Sohbet ve TAB etiketi:** isminin önünde `[ETİKET]`; üstüne gelince klan bilgisi görünür
- **Sıralama:** XP ve öldürmeye göre klan listesi
- **Onay menüleri:** dağıtma, atma, devretme gibi geri alınamayan her işlem önce "Emin misin?" diye sorar
- Bütün mesajlar `mesajlar.yml` dosyasında, MiniMessage biçiminde (renk, gradyan)

## Komutlar
| Komut | Açıklama |
|---|---|
| `/klan` | Klan menüsü (her şey buradan) |
| `/klan kur <isim> <etiket>` | Klan kur (etiket 2-5 harf) |
| `/klan davet <oyuncu>` | Davet et |
| `/klan katil <klan>` | Davet edildiğin ya da açık bir klana katıl |
| `/klan ayril` | Klandan ayrıl |
| `/klan at / terfi / tenzil <oyuncu>` | Üye at, rütbe yükselt / düşür |
| `/klan devret <oyuncu>` | Liderliği devret |
| `/klan dagit` | Klanı dağıt (lider) |
| `/klan depo` | Ortak depo |
| `/klan banka yatir/cek <miktar>` | Klan bankası |
| `/klan ev` / `/klan evayarla` | Klan evine ışınlan / evi ayarla |
| `/klan xp <miktar\|hepsi>` | Kendi XP'ni klana bağışla |
| `/klan xp -<miktar>` / `sifirla` | Klandan XP çek / sıfırla (lider) |
| `/klan ittifak <klan>` / `ittifak boz <klan>` | İttifak iste / boz |
| `/klan dusman <klan>` | Savaş ilan et (tekrar yazınca barış) |
| `/klan kale` | Kale menüsü (kur, sınırı göster, savunma yetkisi, kaldır) |
| `/klan kale kur / sinir / kaldir` | Aynısı komutla |
| `/klan bilgi [klan]` / `/klan top` | Klan bilgisi / sıralama |
| `/kc [mesaj]` | Klan sohbeti |
| `/ic <mesaj>` | İttifak sohbeti |
| `/klan yenile` | Ayarları yeniden yükle (yönetici) |
| `/klan xp <klan> <miktar>` | Klana XP ver / al (yönetici) |

`klansistemi.yonetici` (varsayılan OP): yönetici komutları, ev ve kale taşıma beklemesine takılmaz.
`klansistemi.kale.gec` (varsayılan kapalı): bütün kalelerde korumayı yok sayar.

## PlaceholderAPI
`%klan_etiket%`, `%klan_etiket_bosluklu%`, `%klan_etiket_duz%`, `%klan_isim%`, `%klan_rutbe%`, `%klan_seviye%`, `%klan_uye%`, `%klan_cevrimici%`, `%klan_oldurme%`, `%klan_banka%`

TAB veya sohbet eklentin varsa `config.yml` içinden `sohbet-etiketi` / `tab-etiketi` kapatıp bu etiketleri kullanabilirsin.

## Kurulum
1. [CurseForge](https://www.curseforge.com/minecraft/bukkit-plugins/clans-klansistemi) sayfasından ya da [Releases](../../releases) kısmından `KlanSistemi-x.x.x.jar` dosyasını indirin.
2. Sunucunun `plugins` klasörüne atın ve sunucuyu yeniden başlatın.
3. İsteğe bağlı: banka için **Vault** + bir ekonomi eklentisi, etiketler için **PlaceholderAPI**.

## Ayarlar (özet)
```yaml
kurma-ucreti: 0            # Vault varsa klan kurma ücreti
seviyeler:                 # her seviye: gereken XP, üye sınırı, depo satırı
  - {xp: 0,    uye: 5,  depo-satir: 1}
  - {xp: 300,  uye: 8,  depo-satir: 2}
  # ...
xp:
  mob: 1
  oyuncu: 10               # düşman klandan ise 2 katı
  cevrimici: 2             # her 10 dakikada üye başına
  bagis: true
  bagis-orani: 1.0         # 1 XP puanı = kaç klan XP'si
kafa-etiketi:
  acik: true               # her oyuncuya ayrı scoreboard verir
  renk-klan: green
  renk-muttefik: aqua
  renk-dusman: red
efektler:
  kurma-kutlamasi: true
  seviye-efekti: true
  savas-sinematigi: true
kale:
  acik: true               # false = kale özelliği tamamen kapalı
  spawn-uzaklik: 500
  bosluk: 100              # iki kale arası zorunlu boşluk
  acilma: yetkili          # yetkili | herkes
  baskin-dakika: 15
  sancak-can: 20
  # ... tamamı config.yml içinde
muttefik-dost-atesi: false
max-muttefik: 3
```

> Kafa üstü etiket her oyuncuya ayrı bir scoreboard verir. Başka bir eklenti oyuncuya kendi scoreboard'unu (sidebar vb.) vermişse KlanSistemi o oyuncuya dokunmaz; çakışma olursa `kafa-etiketi.acik: false` yapın.

**Uyumluluk:** Paper 1.20.1 – 1.21.x (Spigot desteklenmez), Java 17+

## Derleme
```sh
./gradlew build
# çıktı: build/libs/KlanSistemi-1.1.0.jar
```

## Lisans
MIT
