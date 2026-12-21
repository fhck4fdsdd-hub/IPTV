package at.nightwave.iptv;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A scalable moonlit landscape, also used for the individual profile thumbnails. */
final class NightScene extends View {
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Mist mist=new Mist();
    private final Path[] ridges=new Path[5];
    private final Shader[] slopes=new Shader[5];
    private final float[] stars=new float[145*3];
    private final int[] colors=new int[145];
    private Shader sky,moon,overlay;
    private float x,y,radius;
    private final int seed;
    private final boolean portrait;
    NightScene(Context context,int seed,boolean portrait){
        super(context);this.seed=seed;this.portrait=portrait;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void fill(int color){brush.setShader(null);brush.setColor(color);}
    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){
        float w=width,h=height,side=Math.min(w,h);
        if(side<=0)return;
        x=w*(portrait?.26f+.48f*Math.floorMod(seed,11)/10f:.77f);
        y=h*(portrait?.36f:.37f);radius=side*(portrait?.19f:.132f);
        Random random=new Random(seed);
        sky=new RadialGradient(x,y,side*.73f,new int[]{0xffa4afae,0xff394647,0xff101215,0xff030406},
            new float[]{0,.32f,.74f,1},Shader.TileMode.CLAMP);
        for(int i=0;i<colors.length;i++){
            colors[i]=Color.argb(40+random.nextInt(126),255,255,255);
            stars[3*i]=random.nextFloat()*w;stars[3*i+1]=random.nextFloat()*h*.60f;
            stars[3*i+2]=side*(.00045f+random.nextFloat()*.0012f);
        }
        moon=new LinearGradient(x,y-radius,x,y+radius,0xffffffff,0xffaaaaaa,Shader.TileMode.CLAMP);
        for(int layer=0;layer<ridges.length;layer++){
            Path ridge=ridges[layer]=new Path();
            ridge.reset();ridge.moveTo(0,h);
            double phase=random.nextDouble()*6;
            for(int i=0;i<=200;i++){
                float u=i/200f;
                double shape=.077*Math.sin(u*11+phase)+.042*Math.sin(u*24+phase)+.018*Math.cos(u*68)+.016*random.nextDouble();
                ridge.lineTo(u*w,(float)(h*(.49+layer*.087+shape)));
            }
            ridge.lineTo(w,h);ridge.close();
            int shade=60-layer*14;
            slopes[layer]=new LinearGradient(0,h*(.45f+layer*.087f),0,h*(.69f+layer*.087f),
                Color.rgb(shade,shade,shade),layer<3?0xff777777:0xff030303,Shader.TileMode.CLAMP);
        }
        if(!portrait){
            overlay=new LinearGradient(0,0,w,0,new int[]{0x9905090b,0x7006090b,0x00000000},
                new float[]{0,.32f,.78f},Shader.TileMode.CLAMP);
            mist.setBounds(0,0,width,height);
        }
    }
    @Override protected void onDraw(Canvas c){
        if(sky==null)return;
        int w=getWidth(),h=getHeight();
        fill(Color.WHITE);brush.setShader(sky);c.drawRect(0,0,w,h,brush);
        for(int i=0;i<colors.length;i++){
            fill(colors[i]);c.drawCircle(stars[3*i],stars[3*i+1],stars[3*i+2],brush);
        }
        fill(Color.WHITE);brush.setShader(moon);c.drawCircle(x,y,radius,brush);
        for(int layer=0;layer<ridges.length;layer++){
            brush.setShader(slopes[layer]);c.drawPath(ridges[layer],brush);
        }
        if(!portrait){
            brush.setShader(overlay);c.drawRect(0,0,w,h,brush);
            mist.ribbons(c,h);
        }
    }
}
