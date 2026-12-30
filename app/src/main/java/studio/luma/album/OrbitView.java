package studio.luma.album;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Random;
import static java.lang.Math.*;

/** A twisted annulus of fine contours, with dust moving through the same field. */
final class OrbitView extends View {
    enum State { IDLE, LISTENING, THINKING, COMPLETE }
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private final float[] dust=new float[1500];
    private final Shader glow=new RadialGradient(0,0,96,
        new int[]{0x142d7dd9,0x30468fe2,0x112866aa,0x002866aa},new float[]{0,.44f,.68f,1},Shader.TileMode.CLAMP);
    private final Shader silk=new LinearGradient(-56,-45,49,60,
        new int[]{0xff62aafa,0xffd5faff,0xff5faaff,0xff96deff,0xffebffff},
        new float[]{0,.24f,.53f,.77f,1},Shader.TileMode.CLAMP);
    private final double[] x=new double[144],y=new double[144],wave=new double[144],width=new double[144];
    private State state=State.IDLE;
    private long since,frame;
    private double phase;

    OrbitView(Context context) {
        super(context);
        Random rng=new Random(43);
        for(int k=0;k<dust.length;k++)dust[k]=rng.nextFloat();
        for(int j=0;j<x.length;j++) {
            double t=j*2*PI/x.length;
            x[j]=cos(t);y[j]=sin(t);
        }
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void state(State next) {
        state=next;
        since=SystemClock.uptimeMillis();
        invalidate();
    }
    @Override protected void onDraw(Canvas c) {
        long now=SystemClock.uptimeMillis();
        boolean motion=ValueAnimator.areAnimatorsEnabled();
        double age=(now-since)*.001;
        if(state==State.COMPLETE && age>1.25)state=State.IDLE;
        if(motion)phase+=min(60,now-frame)*(state==State.THINKING?.0024:state==State.LISTENING?.0015:.00053);
        frame=now;
        double pulse=state==State.LISTENING?.08*sin(phase*6):state==State.COMPLETE && motion?.13*sin(age*PI/1.25):.018*sin(phase*2);
        float scale=(float)(min(getWidth()/180f,getHeight()/192f)*(1+pulse));
        c.translate(getWidth()*.5f,getHeight()*.5f);
        c.scale(scale,scale);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(glow);paint.setAlpha(255);
        c.drawRect(-96,-96,96,96,paint);
        c.rotate((float)(phase*14));
        paint.setShader(silk);
        paint.setStyle(Paint.Style.STROKE);
        for(int j=0;j<x.length;j++) {
            double t=j*2*PI/x.length;
            wave[j]=7*sin(2*t+phase)+3*cos(3*t-phase);
            width[j]=12*sin(1.5*t+phase*.58)+4*cos(2.5*t-phase);
        }
        // The half twist connects opposite strands at the seam.
        for(int n=0;n<=16;n++) {
            double f=n/16.0-1;
            path.rewind();
            for(int k=0;k<=x.length*2;k++) {
                int j=k%x.length;
                double u=k/x.length%2==0?f:-f;
                double r=56+wave[j]+width[j]*u+5*cos(2*PI*j/x.length+phase)*u*u;
                float px=(float)(x[j]*r),py=(float)(y[j]*r);
                if(k==0)path.moveTo(px,py);else path.lineTo(px,py);
            }
            if(n%4==0){
                paint.setAlpha(18);paint.setStrokeWidth(4);
                c.drawPath(path,paint);
            }
            paint.setAlpha(n%8==0?225:126);paint.setStrokeWidth(n%8==0?.82f:.42f);
            c.drawPath(path,paint);
        }
        paint.setShader(null);paint.setColor(0xffbfe9ff);paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<dust.length;i+=3) {
            float t=dust[i],d=dust[i+1],z=dust[i+2];
            double angle=t*2*PI+phase*(.3+z*.18);
            double r=i%4==0?18+d*74:55+(d-.5)*34+8*sin(angle*2+phase);
            paint.setAlpha((int)((.55+.45*sin(phase*3+t*46))*(60+190*z)));
            c.drawCircle((float)(cos(angle)*r),(float)(sin(angle)*r),.25f+.75f*z*z,paint);
        }
        if(motion && isShown() && getWindowVisibility()==VISIBLE)postInvalidateDelayed(33);
    }
}
