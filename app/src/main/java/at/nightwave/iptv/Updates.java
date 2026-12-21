package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.*;
import java.security.MessageDigest;
import java.util.concurrent.*;
import org.json.*;
import okhttp3.*;

final class Updates {
    private static final String REPO="fhck4fdsdd-hub/IPTV";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final OkHttpClient client=new OkHttpClient.Builder().followSslRedirects(false)
        .callTimeout(90,TimeUnit.SECONDS).build();
    private static boolean busy;
    static void menu(MainActivity a){
        boolean auto=a.device().getBoolean("updates",false);
        new AlertDialog.Builder(a).setTitle("Updates über GitHub")
            .setItems(new String[]{"Jetzt prüfen",auto?"Tägliche Prüfung ausschalten":"Täglich beim Start prüfen"},(d,i)->{
                if(i==0)check(a,false);
                else {a.device().edit().putBoolean("updates",!auto).apply();if(!auto)check(a,false);}
            }).setNegativeButton("Zurück",null).show();
    }
    static void start(MainActivity a){
        if(a.device().getBoolean("updates",false) && System.currentTimeMillis()-a.device().getLong("checked",0)>86400000L)check(a,true);
    }
    static boolean newer(String version,String installed){
        if(!version.matches("[0-9]{1,6}([.][0-9]{1,6}){2}"))return false;
        String[] x=version.split("[.]"),y=installed.split("[.]");
        for(int i=0;i<3;i++){
            int diff=Integer.parseInt(x[i])-Integer.parseInt(y[i]);
            if(diff!=0)return diff>0;
        }
        return false;
    }
    static JSONObject asset(JSONObject release,String version)throws Exception{
        if(release.optBoolean("draft")||release.optBoolean("prerelease")||!("v"+version).equals(release.getString("tag_name")))throw new IOException();
        String path="https://github.com/"+REPO+"/releases/download/v"+version+"/NightWave-IPTV-"+version+".apk";
        JSONArray assets=release.getJSONArray("assets");
        for(int i=0;i<assets.length();i++){
            JSONObject file=assets.getJSONObject(i);
            if(path.equals(file.optString("browser_download_url")) && file.optString("digest").matches("sha256:[a-f0-9]{64}"))return file;
        }
        throw new IOException();
    }
    private static boolean alive(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    private static void check(MainActivity a,boolean quiet){
        if(busy)return;
        busy=true;
        if(!quiet)a.toast("Prüfe GitHub …");
        queue.execute(()->{
            try{
                JSONObject release=new JSONObject(Network.text("https://api.github.com/repos/"+REPO+"/releases/latest",512*1024));
                String version=release.getString("tag_name").substring(1);
                String installed=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
                JSONObject file=newer(version,installed)?asset(release,version):null;
                a.runOnUiThread(()->{
                    busy=false;if(!alive(a))return;
                    a.device().edit().putLong("checked",System.currentTimeMillis()).apply();
                    if(file==null){if(!quiet)a.toast("NightWave "+installed+" ist aktuell");return;}
                    new AlertDialog.Builder(a).setTitle("NightWave "+version+" verfügbar")
                        .setMessage("Signierte APK von GitHub laden und prüfen? Android fragt vor der Installation nach.")
                        .setPositiveButton("Herunterladen",(d,w)->download(a,file,version)).setNegativeButton("Später",null).show();
                });
            }catch(Exception e){a.runOnUiThread(()->{busy=false;if(alive(a)&&!quiet)a.toast("Updateprüfung fehlgeschlagen");});}
        });
    }
    @SuppressWarnings("deprecation")
    private static android.content.pm.Signature[] signers(PackageInfo app){
        return Build.VERSION.SDK_INT>=28?app.signingInfo.getApkContentsSigners():app.signatures;
    }
    private static void download(MainActivity a,JSONObject file,String version){
        if(busy)return;
        busy=true;a.toast("Update wird geladen und geprüft …");
        queue.execute(()->{
            File folder=new File(a.getCacheDir(),"updates"),apk=new File(folder,"NightWave.apk");
            try{
                if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException();
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                try(Response response=client.newCall(new Request.Builder().url(file.getString("browser_download_url")).build()).execute()){
                    if(!response.isSuccessful()||response.body()==null)throw new IOException();
                    try(InputStream input=response.body().byteStream();FileOutputStream out=new FileOutputStream(apk)){
                        byte[] bytes=new byte[32768];int total=0,n;
                        while((n=input.read(bytes))!=-1){
                            if((total+=n)>100*1024*1024)throw new IOException();
                            digest.update(bytes,0,n);out.write(bytes,0,n);
                        }
                    }
                }
                StringBuilder hash=new StringBuilder("sha256:");
                for(byte b:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
                if(!hash.toString().equals(file.getString("digest")))throw new IOException();
                PackageManager pm=a.getPackageManager();
                int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
                PackageInfo installed=pm.getPackageInfo(a.getPackageName(),flags),update=pm.getPackageArchiveInfo(apk.getPath(),flags);
                if(update==null||!installed.packageName.equals(update.packageName)||!version.equals(update.versionName)
                    ||update.versionCode<=installed.versionCode||signers(installed).length!=1
                    ||!java.util.Arrays.equals(signers(installed),signers(update)))throw new IOException();
                a.runOnUiThread(()->{
                    busy=false;if(!alive(a))return;
                    try{
                        if(!pm.canRequestPackageInstalls()){
                            new AlertDialog.Builder(a).setTitle("Installation erlauben")
                                .setMessage("Erlaube NightWave als Installationsquelle und wähle anschließend erneut „Jetzt prüfen“.")
                                .setPositiveButton("Einstellungen",(d,w)->{
                                    try{a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}
                                    catch(Exception e){a.toast("Installation auf diesem Gerät nicht verfügbar");}
                                }).setNegativeButton("Abbrechen",null).show();return;
                        }
                        Uri uri=FileProvider.getUriForFile(a,a.getPackageName()+".updates",apk);
                        a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    }catch(Exception e){a.toast("Installation auf diesem Gerät nicht verfügbar");}
                });
            }catch(Exception e){apk.delete();a.runOnUiThread(()->{busy=false;if(alive(a))a.toast("Download oder Prüfung fehlgeschlagen. Keine Installation.");});}
        });
    }
}
