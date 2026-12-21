package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;

final class Profiles {
    private final MainActivity host;
    private final SharedPreferences prefs;
    private final Runnable done;
    private final Dialog dialog;
    Profiles(MainActivity host,boolean startup,Runnable done){
        this.host=host;this.done=done;
        prefs=host.getSharedPreferences("profiles",0);
        dialog=new Dialog(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d->host.profilesClosed(this));
        if(startup){
            dialog.setCancelable(false);
            dialog.setOnKeyListener((d,key,event)->{
                if(key!=KeyEvent.KEYCODE_BACK)return false;
                if(event.getAction()==KeyEvent.ACTION_UP)host.confirmExit();
                return true;
            });
        }
    }
    static String current(Context c){
        SharedPreferences p=c.getSharedPreferences("profiles",0);
        return p.getString("name."+p.getString("active","main"),"Hauptprofil");
    }
    private List<String> ids(){
        List<String> result=new ArrayList<>();result.add("main");
        for(String key:prefs.getAll().keySet())if(key.startsWith("name.") && !key.equals("name.main"))result.add(key.substring(5));
        return result;
    }
    private void select(String id){
        prefs.edit().putString("active",id).apply();
        dialog.dismiss();done.run();
    }
    private void edit(String id){
        EditText name=host.field("Profilname",id==null?"":prefs.getString("name."+id,"Hauptprofil"),android.text.InputType.TYPE_CLASS_TEXT);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        AlertDialog form=new AlertDialog.Builder(host).setTitle(id==null?"Profil erstellen":"Profil umbenennen")
            .setView(name).setNegativeButton("Abbrechen",null).setPositiveButton("Speichern",null).show();
        form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(value.isEmpty()){name.setError("Bitte einen Namen eingeben");return;}
            for(String other:ids())if(!other.equals(id) && prefs.getString("name."+other,"Hauptprofil").equalsIgnoreCase(value)){
                name.setError("Name bereits vergeben");return;
            }
            String target=id==null?UUID.randomUUID().toString():id;
            prefs.edit().putString("name."+target,value).apply();
            form.dismiss();select(target);
        });
    }
    void dismiss(){dialog.dismiss();}
    void show(){
        FrameLayout screen=new FrameLayout(host);
        screen.setBackgroundColor(Ui.BG);
        NightScene art=new NightScene(host,38,false);
        screen.addView(art,new FrameLayout.LayoutParams(-1,-1));
        ScrollView scroll=new ScrollView(host);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        screen.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout stack=host.vertical();stack.setGravity(Gravity.CENTER_VERTICAL);
        boolean wide=host.getResources().getConfiguration().screenWidthDp>=600;
        int inset=hostSize(wide?48:18);
        stack.setPadding(inset,hostSize(28),hostSize(12),hostSize(28));
        scroll.addView(stack);
        TextView brand=host.text("NIGHTWAVE",wide?26:21,Ui.ACCENT,true);
        brand.setLetterSpacing(.15f);
        host.add(stack,brand,-2,-2,4);
        host.add(stack,host.text("Profil wählen",17,Ui.TEXT2,false),-2,-2,18);
        String active=prefs.getString("active","main");
        View selected=null;
        List<String> all=ids();Collections.sort(all);
        all.remove("main");all.add(0,"main");
        all.add(null);
        int size=wide?70:60;
        for(String id:all){
            boolean add=id==null;
            String label=add?"Profil hinzufügen":prefs.getString("name."+id,"Hauptprofil");
            LinearLayout row=host.horizontal();row.setFocusable(true);
            row.setClipChildren(false);row.setClipToPadding(false);
            row.setContentDescription(label);row.setTag(add?"profile:add":"profile:"+id);
            row.setOnClickListener(v->{if(add)edit(null);else select(id);});
            if(!add)row.setOnLongClickListener(v->{edit(id);return true;});
            FrameLayout tile=new FrameLayout(host);
            tile.setBackground(Ui.round(host,0xff151515,12));tile.setClipToOutline(true);
            if(!add)tile.addView(new NightScene(host,id.hashCode(),true),new FrameLayout.LayoutParams(-1,-1));
            String initial=add?"+":label.substring(0,label.offsetByCodePoints(0,1)).toUpperCase(Locale.GERMAN);
            TextView letter=host.text(initial,add?31:22,Ui.TEXT,true);
            letter.setGravity(add?Gravity.CENTER:Gravity.BOTTOM|Gravity.START);
            if(!add)letter.setPadding(hostSize(7),0,0,hostSize(2));
            tile.addView(letter,new FrameLayout.LayoutParams(-1,-1));
            host.beside(row,tile,size,size);
            TextView name=host.text(label,wide?20:17,Ui.MUTED,true);
            name.setSingleLine();name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setShadowLayer(5,0,1,0xff000000);
            row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
            tile.setForeground(Ui.stroke(host,0,12,1,0xff555555));
            row.setOnFocusChangeListener((v,focus)->{
                tile.setForeground(Ui.stroke(host,0,12,focus?3:1,focus?Ui.ACCENT:0xff555555));
                name.setTextColor(focus?Ui.TEXT:Ui.MUTED);
                name.animate().translationX(focus?hostSize(9):0).setDuration(180).start();
                Ui.animateFocus(tile,focus,1.10f,hostSize(4));
            });
            host.add(stack,row,wide?340:-1,size+8,6);
            if(active.equals(id))selected=row;
        }
        host.add(stack,host.button("Profil bearbeiten",()->{
            String[] names=new String[all.size()-1];
            for(int i=0;i<names.length;i++)names[i]=prefs.getString("name."+all.get(i),"Hauptprofil");
            new AlertDialog.Builder(host).setTitle("Profil bearbeiten").setItems(names,(d,n)->edit(all.get(n))).show();
        },false),-2,-2,0);
        dialog.setContentView(screen);dialog.show();
        if(selected!=null)selected.requestFocus();
        stack.setAlpha(0f);stack.setTranslationX(-hostSize(15));
        stack.animate().alpha(1).translationX(0).setDuration(300).start();
        art.setAlpha(0f);art.setScaleX(1.05f);art.setScaleY(1.05f);
        art.animate().alpha(1).scaleX(1).scaleY(1).setDuration(800).start();
    }
    private int hostSize(int dp){return Ui.dp(host,dp);}
}
