package at.nightwave.iptv;

import android.content.Context;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Display and calendar boundaries only. Playback and alarms use absolute instants. */
final class AppTime {
    private static final ZoneId CENTRAL=ZoneId.of("Europe/Vienna");
    private static volatile boolean device;
    static final DateTimeFormatter CLOCK=pattern("HH:mm");
    static final DateTimeFormatter DAY=pattern("EEE dd.MM.");
    static final DateTimeFormatter RECORDING=pattern("EEE dd.MM.  HH:mm");
    static final DateTimeFormatter CATALOG=pattern("dd.MM.yyyy HH:mm");
    private static DateTimeFormatter pattern(String format){
        return DateTimeFormatter.ofPattern(format,Locale.GERMANY);
    }
    static void init(Context c){device=c.getSharedPreferences("display",0).getBoolean("deviceZone",false);}
    static void useDevice(Context c,boolean enabled){
        c.getSharedPreferences("display",0).edit().putBoolean("deviceZone",enabled).apply();
        device=enabled;
    }
    static boolean followsDevice(){return device;}
    static ZoneId zone(){return device?ZoneId.systemDefault():CENTRAL;}
    static String format(DateTimeFormatter formatter,long millis){
        return formatter.withLocale(Locale.getDefault()).format(Instant.ofEpochMilli(millis).atZone(zone()));
    }
    static String clock(long millis){return format(CLOCK,millis);}
}
