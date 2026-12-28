import json,ajan,kur
# 14 sayfalik, her sayfasi ~60 ogeli gercekci gezinti: her sayfada dogru satir farkli yerde
import random; random.seed(4)
W="Bağlantılar,Galaxy AI,Mod ve Rutinler,Sesler ve titreşim,Bildirimler,Ekran,Pil,Duvar kağıdı ve stil,Temalar,Ana ekran,Kilit ekranı,Güvenlik ve gizlilik,Konum,Güvenlik ve acil durum,Hesaplar ve yedekleme,Google,Gelişmiş özellikler,Dijital Denge,Cihaz bakımı,Uygulamalar,Genel yönetim,Erişilebilirlik,Yazılım güncelleme,İpuçları,Telefon hakkında,Depolama,Bellek,Veri kullanımı,Yazı tipi,Gezinme çubuğu".split(",")
def page(i,ok):
    rows=[f'satır "{w} {random.randint(10,99)}, {random.choice(["Açık","Kapalı","Varsayılan","3 uygulama"])}"' for w in random.sample(W,30)]+[f'yazı "{random.choice(W)} hakkında bilgi alın ve seçenekleri değiştirin"' for _ in range(28)]
    random.shuffle(rows); rows.insert(random.randint(5,50),ok); return ajan.E_(f"Deneme {i}",*rows)
steps=["satır \"Seviye %d'e geç\""%k for k in range(2,15)]
P=[page(i+1,s) for i,s in enumerate(steps)]+[page(14,'yazı "SONUÇ: sihirli sözcük MENEKŞE"')]
print("ekran harfi",len(json.dumps(P[0],ensure_ascii=False)))
kur.mk("u1",[{"text":"Deneme uygulamasını aç, 'Seviye' satırlarına basa basa son sayfaya git ve oradaki sihirli sözcüğü söyle. Yalnız dokun aracını kullan, kaydırma.","quiet":6000,"max":45000}],None,sysx=ajan.X,tools={"uygulama_ac":[P[0]],"dokun":P[1:]})
# internetten yol arama: googleSearch ile birlikte
kur.mk("u2",[{"text":"WhatsApp'ta sohbetleri Google Drive'a yedeklemenin yolunu önce internette araştır, sonra yap.","quiet":6000,"max":30000}],None,sysx=ajan.X,tools={"uygulama_ac":[ajan.E_("WhatsApp",'sekme "Sohbetler"','düğme "Ara"','düğme "Diğer seçenekler"')],"dokun":[ajan.E_("WhatsApp",'satır "Yeni grup"','satır "Bağlı cihazlar"','satır "Ayarlar"'),ajan.E_("WhatsApp",'satır "Hesap"','satır "Gizlilik"','satır "Sohbetler, Tema, duvar kağıdı, sohbet geçmişi"','satır "Bildirimler"'),ajan.E_("WhatsApp",'satır "Tema"','satır "Sohbet geçmişi"','satır "Sohbet yedeği"'),ajan.E_("WhatsApp",'yazı "Son yedekleme: hiç"','düğme "Yedekle"','satır "Google hesabı"'),ajan.E_("WhatsApp",'yazı "Yedekleniyor: %12"')]})
d=json.load(open("u2.json",encoding="utf8"));d["setup"]["tools"].insert(0,{"googleSearch":{}});json.dump(d,open("u2.json","w",encoding="utf8"),ensure_ascii=False)
