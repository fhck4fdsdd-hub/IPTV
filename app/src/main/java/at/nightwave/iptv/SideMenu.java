package at.nightwave.iptv;

import android.view.*;
import android.widget.*;
import android.graphics.drawable.GradientDrawable;
import java.util.function.Consumer;

final class SideMenu extends FrameLayout {
    private final FrameLayout shade;
    private final ScrollView drawer;
    private final LiveStage stage;
    private final View active;
    private View previous,first;
    private final View[] tools=new View[3];

    private View icon(MainActivity a,int index){
        return new View(a){
            final android.graphics.Paint pen=new android.graphics.Paint(1);
            @Override protected void onDraw(android.graphics.Canvas c){
                c.translate(getWidth()/2f,getHeight()/2f);
                float unit=getResources().getDisplayMetrics().density;
                c.scale(unit,unit);
                pen.setStyle(android.graphics.Paint.Style.STROKE);
                pen.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                pen.setStrokeWidth(1.9f);
                pen.setColor(isFocused()||isPressed()?Ui.BG:Ui.TEXT);
                if(index==0){
                    c.drawCircle(-2,-2,7,pen);c.drawLine(3,3,9,9,pen);
                }else if(index==1){
                    c.drawCircle(0,0,9,pen);
                    pen.setStyle(android.graphics.Paint.Style.FILL);
                    pen.setColor(0xffed5353);c.drawCircle(0,0,5,pen);
                }else{
                    c.drawCircle(0,0,3,pen);c.drawCircle(0,0,7.5f,pen);
                    pen.setStrokeWidth(3);
                    for(int i=0;i<8;i++){c.drawLine(0,8,0,9.5f,pen);c.rotate(45);}
                }
            }
        };
    }
    private boolean opened;
    private final int width;

    SideMenu(MainActivity a,LiveStage content,String current,Consumer<String> choose){
        super(a);
        stage=content;
        addView(content);
        shade=new FrameLayout(a);
        shade.setBackgroundColor(0x62000000);
        shade.setOnClickListener(v->close());
        addView(shade);
        drawer=new ScrollView(a);
        drawer.setClickable(true);
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xea1c2424,0xd6111416,0xc407080a});
        float radius=dp(24);
        glass.setCornerRadii(new float[]{0,0,radius,radius,radius,radius,0,0});
        glass.setStroke(dp(1),0x38ffffff);
        drawer.setBackground(glass);drawer.setClipToOutline(true);
        drawer.setElevation(dp(14));
        drawer.setVerticalScrollBarEnabled(false);
        width=Math.min(dp(308),getResources().getDisplayMetrics().widthPixels*4/5);
        shade.addView(drawer,new LayoutParams(width,-1));
        LinearLayout stack=a.vertical();
        stack.setPadding(dp(18),dp(32),dp(18),dp(24));
        drawer.addView(stack);
        TextView heading=a.text(Labels.get(R.string.nw_library),12,Ui.ACCENT,true);
        LinearLayout header=a.horizontal();
        header.setGravity(Gravity.CENTER_VERTICAL);
        heading.setLetterSpacing(.1f);heading.setPadding(dp(6),0,0,0);
        header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        String[] actions={"Suche","Aufnahmen","Einstellungen"};
        for(int i=0;i<actions.length;i++){
            String name=actions[i];
            View v=tools[i]=icon(a,i);
            v.setContentDescription(Labels.display(name));v.setTooltipText(Labels.display(name));v.setTag("nav:"+name);
            v.setFocusable(true);v.setBackground(Ui.pill(a,0,22));
            v.setOnClickListener(clicked->activate(name,choose));
            header.addView(v,dp(44),dp(44));
        }
        a.add(stack,header,-1,-2,16);
        View selected=null;
        String[] names={"Aktuelles","Live-TV","Filme","Serien","Favoriten"};
        for(String name:names){
            boolean here=current.equals(name);
            TextView t=a.text(Labels.display(name),16,Ui.TEXT,true);
            t.setTextColor(Ui.textStates(Ui.TEXT,Ui.BG,Ui.ACCENT));
            t.setBackground(Ui.pill(a,0,14));t.setSelected(here);
            t.setPadding(dp(16),0,dp(12),0);
            t.setGravity(Gravity.CENTER_VERTICAL);t.setFocusable(true);
            t.setTag("nav:"+name);
            t.setOnClickListener(v->activate(name,choose));
            a.add(stack,t,-1,48,5);
            if(here)selected=t;
        }
        first=stack.getChildAt(1);
        active=current.equals("Suche")?tools[0]:selected==null?first:selected;
        shade.setVisibility(GONE);
    }
    private void activate(String name,Consumer<String> choose){
        if(close())postDelayed(()->{if(isAttachedToWindow() && !opened)choose.accept(name);},155);
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    void open(){
        if(opened || stage.inFullscreen())return;
        previous=findFocus();opened=true;
        stage.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        shade.animate().cancel();drawer.animate().cancel();
        shade.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        shade.setVisibility(VISIBLE);shade.setAlpha(0);drawer.setTranslationX(-width);
        shade.animate().alpha(1).setDuration(160).start();
        drawer.animate().translationX(0).setDuration(190).start();
        active.requestFocus();
    }
    boolean close(){
        if(!opened)return false;
        opened=false;
        shade.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        stage.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        shade.animate().alpha(0).setDuration(150).withEndAction(()->shade.setVisibility(GONE)).start();
        drawer.animate().translationX(-width).setDuration(150).start();
        if(previous==null || !previous.requestFocus())stage.requestFocus();
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN && !stage.inFullscreen()){
            int key=event.getKeyCode();
            if(opened){
                View current=findFocus();
                if(current==first && key==KeyEvent.KEYCODE_DPAD_UP)return tools[0].requestFocus();
                for(int i=0;i<tools.length;i++)if(current==tools[i]){
                    if(key==KeyEvent.KEYCODE_DPAD_DOWN)return first.requestFocus();
                    if(key==KeyEvent.KEYCODE_DPAD_RIGHT && i<2)return tools[i+1].requestFocus();
                    if(key==KeyEvent.KEYCODE_DPAD_LEFT && i>0)return tools[i-1].requestFocus();
                }
            }
            if(opened && key==KeyEvent.KEYCODE_DPAD_RIGHT)return close();
            if(key==KeyEvent.KEYCODE_MENU){if(!close())open();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_LEFT){
                if(opened)return true;
                View focus=findFocus();
                if(focus instanceof Timeline.Row && ((Timeline.Row)focus).leftKey())return true;
                if(focus instanceof EditText && ((EditText)focus).getSelectionStart()>0)return super.dispatchKeyEvent(event);
                // Keep horizontal poster and chip navigation until the left edge.
                if(focus!=null && focus.getParent() instanceof LinearLayout){
                    LinearLayout row=(LinearLayout)focus.getParent();
                    if(row.getOrientation()==LinearLayout.HORIZONTAL){
                        for(int n=row.indexOfChild(focus)-1;n>=0;n--)
                            if(row.getChildAt(n).isShown() && row.getChildAt(n).hasFocusable())return super.dispatchKeyEvent(event);
                    }
                }
                open();return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }
}
