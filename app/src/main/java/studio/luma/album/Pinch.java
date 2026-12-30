package studio.luma.album;

import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;

/** Track a two-finger span even when both fingers start inside a single photo tile. */
abstract class Pinch {
    private final float slop;
    private float initial,previous;
    private boolean active;

    Pinch(View host) {
        slop=ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
    }

    boolean active(){return active;}

    void accept(MotionEvent e) {
        int action=e.getActionMasked();
        if(e.getPointerCount()!=2 || action==MotionEvent.ACTION_POINTER_UP || action==MotionEvent.ACTION_CANCEL) {
            active=false;
            initial=0;
            return;
        }
        float x=e.getX(0),y=e.getY(0);
        float span=(float)Math.hypot(x-e.getX(1),y-e.getY(1));
        if(initial==0) {
            initial=previous=Math.max(span,slop);
            return;
        }
        if(!active && Math.abs(span-initial)<=slop)return;
        active=true;
        span=Math.max(span,slop);
        scale(span/initial,span/previous,(x+e.getX(1))/2,(y+e.getY(1))/2);
        previous=span;
    }

    abstract void scale(float total,float step,float x,float y);
}
