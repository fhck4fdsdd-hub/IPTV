package at.nightwave.iptv;

import android.app.Application;
import android.content.res.Resources;

public final class Labels extends Application {
    private static volatile Resources resources;
    @Override public void onCreate(){
        super.onCreate();
        resources=getResources();
    }
    static String get(int id){return resources.getString(id);}
    static String error(Exception e){
        if("de".equals(resources.getConfiguration().getLocales().get(0).getLanguage()))return Network.errorMessage(e);
        if(e instanceof Network.Failure){
            String code=((Network.Failure)e).code;
            if(code.startsWith("HTTP_"))return "Provider returned HTTP "+code.substring(5)+". Check your account and address.";
            switch(code){
                case "HTTPS":return "HTTP is disabled for this account. Check Privacy & security.";
                case "DNS":return "Server not found. Check the address and network.";
                case "TLS":return "Secure connection failed. Check the certificate and device clock.";
                case "REDIRECT_SECURITY":return "Blocked a redirect from HTTPS to HTTP.";
                case "CONNECT_TIMEOUT":case "RESPONSE_TIMEOUT":case "DOWNLOAD_TIMEOUT":return "Connection timed out. Please try again.";
            }
        }
        return "Cannot load content. Check the address, credentials and network.";
    }
    // Keep saved navigation keys, recording states and provider categories stable.
    static String display(String key){
        switch(key){
            case "Aktuelles":return get(R.string.nw_home);
            case "Alle":return get(R.string.nw_all);
            case "Aufnahmen":return get(R.string.nw_recordings);
            case "Einstellungen":return get(R.string.nw_settings);
            case "Weiter ansehen":return get(R.string.nw_continue_watching);
            case "Live-TV":return get(R.string.nw_live_tv);
            case "Filme":return get(R.string.nw_movies);
            case "Serien":return get(R.string.nw_series);
            case "Favoriten":return get(R.string.nw_favorites);
            case "Suche":return get(R.string.nw_search);
            case "Titel A–Z":return get(R.string.nw_title_a_z);
            case "Titel Z–A":return get(R.string.nw_title_z_a);
            case "Bewertung":return get(R.string.nw_rating);
            case "Geplant":return get(R.string.nw_scheduled);
            case "Aufnahme läuft":return get(R.string.nw_recording);
            case "Gespeichert":return get(R.string.nw_saved);
            case "Empfohlen":return get(R.string.nw_recommended_alt);
            case "Neu hinzugefügt":return get(R.string.nw_recently_added);
            case "Anbieter":return get(R.string.nw_provider_alt_alt);
            case "Kategorien A–Z":return get(R.string.nw_categories_a_z);
            case "Kategorien Z–A":return get(R.string.nw_categories_z_a);
            case "Meiste Sender":return get(R.string.nw_most_channels);
            case "Top Filme":return get(R.string.nw_top_movies);
            case "Nach Bewertung":return get(R.string.nw_by_rating);
            default:return key;
        }
    }
    static String[] display(String[] labels){
        String[] result=labels.clone();
        for(int i=0;i<result.length;i++)result[i]=display(result[i]);
        return result;
    }
}
