package at.nightwave.iptv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Trace the app icon in its native 108-unit coordinate space. */
final class Intro extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path logo=new Path(),stroke=new Path();
    private final PathMeasure measure;
    private final boolean full;
    private final long start=SystemClock.uptimeMillis();
    private final boolean animated=ValueAnimator.areAnimatorsEnabled();
    private Shader halo,shine;
    private float scale;
    Intro(Context context,boolean full){
        super(context);
        this.full=full;
        setContentDescription(full?"NightWave":"Laden");
        setClickable(full);
        if(full)setBackgroundColor(0xff070e19);
        logo.moveTo(23,66);logo.lineTo(23,36);logo.lineTo(51,72);
        logo.lineTo(51,36);logo.lineTo(67,54);logo.lineTo(85,36);logo.lineTo(85,72);
        measure=new PathMeasure(logo,false);
        ink.setStrokeCap(Paint.Cap.ROUND);ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ink.setLetterSpacing(.19f);
    }
    long remaining(){return animated?Math.max(0,1150-(SystemClock.uptimeMillis()-start)):0;}
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        scale=full?Math.min(w/245f,h/188f):Math.min(w,h)/82f;
        halo=new RadialGradient(54,54,94,new int[]{0x3024d4c2,0x15135786,0x00071427},null,Shader.TileMode.CLAMP);
        shine=new LinearGradient(23,36,85,72,0xffa4fff3,0xff28cbbd,Shader.TileMode.CLAMP);
    }
    @Override protected void onDraw(Canvas canvas){
        if(scale<=0)return;
        long ms=animated?SystemClock.uptimeMillis()-start:1150;
        float t=full?Math.min(1,ms/850f):1;
        float pulse=(float)(.5+.5*Math.sin(ms*.0036));
        canvas.save();
        canvas.translate(getWidth()/2f,getHeight()/2f);
        canvas.scale(scale,scale);canvas.translate(-54,full?-63:-54);
        ink.setStyle(Paint.Style.FILL);ink.setShader(halo);ink.setAlpha((int)(160+90*pulse));
        canvas.drawCircle(54,54,94,ink);
        stroke.rewind();
        measure.getSegment(0,measure.getLength()*(1-(1-t)*(1-t)),stroke,true);
        ink.setStyle(Paint.Style.STROKE);ink.setShader(shine);
        ink.setStrokeWidth(12);ink.setAlpha((int)(12+18*pulse));canvas.drawPath(stroke,ink);
        ink.setStrokeWidth(7);ink.setAlpha((int)(190+65*pulse));canvas.drawPath(stroke,ink);
        if(full){
            float label=Math.max(0,Math.min(1,(ms-420)/440f));
            ink.setShader(null);ink.setStyle(Paint.Style.FILL);ink.setColor(0xffe6f5fb);
            ink.setAlpha((int)(255*label));ink.setTextSize(10);
            canvas.drawText("NIGHTWAVE",54,101-5*label,ink);
        }
        canvas.restore();
        if(animated && isShown())postInvalidateDelayed(ms<1100?16:48);
    }
}
