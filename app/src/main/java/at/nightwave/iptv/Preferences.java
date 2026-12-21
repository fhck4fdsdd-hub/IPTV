package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import java.util.*;

final class Preferences {
    static void http(MainActivity a,boolean enabled){
        a.device().edit().putBoolean("http",enabled).apply();
        Network.allowHttp=enabled;
    }
    static void privacy(MainActivity a){
        boolean allowed=Network.allowHttp;
        String address=new Store(a).p.contains("provider")?"Zugang gespeichert":"Kein Zugang";
        Provider p=new Store(a).provider();
        if(p!=null)address=p.type==Provider.Type.M3U_FILE?"Lokale Datei":android.net.Uri.parse(p.address).getScheme().toUpperCase(Locale.ROOT);
        new AlertDialog.Builder(a).setTitle("Datenschutz · "+address)
            .setItems(new String[]{"Datenschutzhinweise",allowed?"HTTP deaktivieren":"HTTP zulassen …","Alle App-Daten löschen …"},(d,i)->{
                if(i==0)new AlertDialog.Builder(a).setTitle("Deine Daten")
                    .setMessage("Zugänge und Katalog werden auf dem Gerät verschlüsselt. Profile, Verlauf, Favoriten, Bildcache und TV-Aufnahmen bleiben lokal. Alle Profile teilen die Anbieter und Aufnahmen.\n\nBeim Laden sehen Anbieter, Stream-, EPG- und Bildserver deine IP-Adresse. Adressen können Zugangsdaten enthalten. Externe Player erhalten die vollständige Stream-Adresse.\n\nOptional fragt der Sportkalender ESPN und TheSportsDB nach Spielplänen und Bildern. Updates kontaktieren GitHub. Diese Dienste sehen die IP-Adresse. Es werden keine Anbieterzugänge an den Kalender oder den Update-Dienst gesendet.\n\nAlle App-Daten löschen entfernt auch Aufnahmen. Exportierte Dateien bleiben erhalten.")
                    .setPositiveButton("OK",null).show();
                if(i==1)new AlertDialog.Builder(a).setTitle(allowed?"HTTP ausschalten?":"Unsicheres HTTP aktivieren?")
                    .setMessage("Gilt für alle Zugänge, Streams, Bilder und EPG auf diesem Gerät. Über HTTP können Dritte im Netzwerk Passwörter mitlesen und Inhalte verändern. Laufende Aufnahmen müssen vorher beendet werden.")
                    .setPositiveButton(allowed?"Ausschalten":"HTTP erlauben",(b,w)->{
                        if(Recorder.active!=null){a.toast("Bitte Aufnahme zuerst beenden");return;}
                        http(a,!allowed);a.recreate();
                    }).setNegativeButton("Abbrechen",null).show();
                if(i==2)new AlertDialog.Builder(a).setTitle("Alle lokalen Daten unwiderruflich löschen?")
                    .setMessage("Alle Anbieter, Profile, PIN, Favoriten, Einstellungen, Aufnahmen und Timer werden entfernt. Die App wird geschlossen.")
                    .setPositiveButton("Alles löschen",(b,w)->{
                        if(!a.getSystemService(ActivityManager.class).clearApplicationUserData())a.toast("Bitte in den Android-Einstellungen löschen");
                    }).setNegativeButton("Abbrechen",null).show();
            }).setNegativeButton("Zurück",null).show();
    }
    static void sources(MainActivity a){
        List<String> names=new ArrayList<>(),keys=new ArrayList<>();
        for(int i=1;i<=8;i++){
            String slot=i==1?"nightwave":"account"+i;
            boolean selected=slot.equals(Store.slot(a));
            boolean saved=a.getSharedPreferences(slot,0).contains("provider");
            if(!saved && !selected && names.contains("Weiteren Anbieter einrichten"))continue;
            keys.add(slot);
            names.add(selected||saved?(selected?"✓  ":"")+"Anbieter "+i+(saved?"":" · leer"):"Weiteren Anbieter einrichten");
        }
        new AlertDialog.Builder(a).setTitle("Anbieter wechseln")
            .setItems(names.toArray(new String[0]),(d,n)->{
                if(keys.get(n).equals(Store.slot(a)))return;
                a.closePreview();a.device().edit().putString("slot",keys.get(n)).apply();
                a.recreate();
            }).setNegativeButton("Zurück",null).show();
    }
    private static final String[] ROWS={"Online-Sportkalender · ESPN und TheSportsDB","Sport aus dem EPG","Empfehlung","Weiterschauen","Favoriten","Filme","Serien"};
    static boolean row(MainActivity a,int i){return a.device().getBoolean(i==0?"sports":"row"+i,i!=0);}
    static void home(MainActivity a){
        boolean[] check=new boolean[ROWS.length];
        for(int i=0;i<check.length;i++)check[i]=row(a,i);
        new AlertDialog.Builder(a).setTitle("Startseite · Bereiche")
            .setMultiChoiceItems(ROWS,check,(d,i,on)->check[i]=on)
            .setPositiveButton("Speichern",(d,w)->{
                SharedPreferences.Editor edit=a.device().edit();
                for(int i=0;i<check.length;i++)edit.putBoolean(i==0?"sports":"row"+i,check[i]);
                edit.apply();a.render();
            }).setNegativeButton("Abbrechen",null).show();
    }
}
