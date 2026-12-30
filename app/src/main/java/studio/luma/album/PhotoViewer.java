package studio.luma.album;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.Screen.*;
import static studio.luma.album.R.string.*;

final class PhotoViewer extends Dialog {
    private final MainActivity a;
    private final Item item;
    private final Photo photo;
    private final FrameLayout stage,controls;
    private final ImageView favorite;
    private View sheet,shade;
    private boolean showingSuggestions;
    private boolean closing,changed,visible=true;
    private ValueAnimator transition;

    PhotoViewer(MainActivity activity,Item media,ImageView origin) {
        super(activity,R.style.Viewer);
        a=activity;
        item=media;
        stage=new FrameLayout(a);
        photo=new Photo(origin);
        stage.addView(photo);
        controls=new FrameLayout(a);
        controls.setAlpha(0);
        stage.addView(controls);
        LinearLayout top=a.box(true);
        a.pad(top,14,10);
        ImageView back=a.button(R.drawable.ic_back,dismiss,WHITE,this::close);
        a.shape(back,0x75242628,24);
        a.add(top,back,46,46,0);
        TextView info=a.text(item.day,15,WHITE,true);
        info.setGravity(Gravity.CENTER);
        info.setShadowLayer(6,0,2,Color.BLACK);
        a.add(top,info,0,WRAP,1);
        favorite=a.button(R.drawable.ic_heart,star,WHITE,this::favorite);
        a.shape(favorite,0x75242628,24);
        updateHeart();
        a.add(top,favorite,46,46,0);
        controls.addView(top,new FrameLayout.LayoutParams(BOTH,WRAP,Gravity.TOP));

        LinearLayout actions=a.box(true);
        a.shape(actions,0xd02a2b2e,30);
        a.pad(actions,7,3);
        a.add(actions,a.button(R.drawable.ic_info,photo_details,WHITE,this::showInfo),62,48,0);
        a.add(actions,a.button(R.drawable.ic_spark,suggest,0xffa7dfff,()->drawer(true)),62,48,0);
        a.add(actions,a.button(item.video?R.drawable.ic_play:R.drawable.ic_arrow,
            item.video?play:open,WHITE,()->a.open(item)),62,48,0);
        FrameLayout.LayoutParams bar=new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        bar.bottomMargin=a.dp(18);
        controls.addView(actions,bar);
        setContentView(stage);
        Window window=getWindow();
        window.setLayout(BOTH,BOTH);
        if(Build.VERSION.SDK_INT>=30) {
            window.setDecorFitsSystemWindows(false);
            stage.setOnApplyWindowInsetsListener((v,in)->{
                Insets safe=in.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                controls.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                return in;
            });
        }
        setOnDismissListener(d->{
            if(a.preview==this)a.preview=null;
            if(changed && a.active && !a.isDestroyed())a.render();
        });
    }
    @Override public void show() {
        super.show();
        if(Build.VERSION.SDK_INT>=30) {
            WindowInsetsController c=getWindow().getInsetsController();
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        }
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::close);
        photo.post(()->{
            if(!isShowing() || closing)return;
            photo.locate();
            animateTo(1);
        });
        a.images.execute(()->{
            try {
                Bitmap image=a.db.thumb(item,2560);
                a.runOnUiThread(()->{
                    if(!isShowing() || closing)return;
                    photo.bitmap=image;
                    photo.invalidate();
                });
            } catch(Exception e) {
                a.runOnUiThread(()->{if(isShowing())a.toast(a.s(unavailable));});
            }
        });
    }
    private void updateHeart() {
        favorite.setImageResource(item.favorite?R.drawable.ic_saved:R.drawable.ic_heart);
        favorite.setContentDescription(a.s(item.favorite?unstar:star));
    }
    private void favorite() {
        item.favorite=!item.favorite;
        a.db.save(item,"favorite",item.favorite?"1":"0");
        changed=true;
        updateHeart();
        favorite.setScaleX(.82f);favorite.setScaleY(.82f);
        favorite.animate().scaleX(1).scaleY(1).setInterpolator(EASE).setDuration(200).start();
    }
    private void toggle() {
        visible=!visible;
        controls.setVisibility(View.VISIBLE);
        controls.animate().alpha(visible?1:0).setDuration(165).withEndAction(()->{
            if(!visible)controls.setVisibility(View.INVISIBLE);
        }).start();
    }
    @Override public void onBackPressed(){close();}
    private void close() {
        if(sheet!=null){hideInfo();return;}
        if(closing)return;
        closing=true;
        photo.locate();
        animateTo(0);
    }
    private void animateTo(float target) {
        if(transition!=null)transition.cancel();
        controls.animate().cancel();
        transition=ValueAnimator.ofFloat(photo.progress,target);
        transition.setDuration(target==1?320:245);
        transition.setInterpolator(EASE);
        transition.addUpdateListener(anim->{
            float t=(float)anim.getAnimatedValue();
            photo.progress=t;
            controls.setAlpha(visible?t*t:0);
            photo.invalidate();
            if(target==0 && t==0)dismiss();
        });
        transition.start();
    }

    void refreshPalette() {
        if(sheet!=null)drawer(showingSuggestions);
    }
    void showInfo() {drawer(false);}
    private void drawer(boolean suggestions) {
        boolean opening=sheet==null;
        showingSuggestions=suggestions;
        if(!opening) {stage.removeView(sheet);stage.removeView(shade);}
        shade=new View(a);
        shade.setBackgroundColor(0x5a000000);
        shade.setOnClickListener(v->hideInfo());
        stage.addView(shade);
        LinearLayout panel=a.box(false);
        sheet=panel;
        a.shape(sheet,a.surface,26);
        sheet.setClickable(true);
        FrameLayout grip=new FrameLayout(a);
        View handle=new View(a);
        a.shape(handle,a.muted,2);
        grip.addView(handle,new FrameLayout.LayoutParams(a.dp(36),a.dp(4),Gravity.CENTER));
        a.add(panel,grip,BOTH,32,0);
        a.click(grip,this::hideInfo);
        grip.setContentDescription(a.s(dismiss));
        grip.setOnTouchListener(new View.OnTouchListener(){
            float start;
            @Override public boolean onTouch(View v,MotionEvent e) {
                if(sheet==null)return false;
                switch(e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN -> {start=e.getRawY();sheet.animate().cancel();}
                    case MotionEvent.ACTION_MOVE -> sheet.setTranslationY(Math.max(0,e.getRawY()-start));
                    case MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                        float distance=sheet.getTranslationY();
                        if(distance>a.dp(54) || Math.abs(e.getRawY()-start)<a.dp(5))hideInfo();
                        else sheet.animate().translationY(0).setDuration(180).start();
                    }
                }
                return true;
            }
        });
        ScrollView scroll=new ScrollView(a) {
            @Override protected void onMeasure(int width,int height) {
                super.onMeasure(width,MeasureSpec.makeMeasureSpec((int)(stage.getHeight()*.61f),MeasureSpec.AT_MOST));
            }
        };
        scroll.addView(suggestions?a.suggestions(item):a.information(item));
        panel.addView(scroll);
        a.gap(panel,8);
        panel.setPadding(0,0,0,controls.getPaddingBottom()+a.dp(24));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(BOTH,WRAP,Gravity.BOTTOM);
        lp.bottomMargin=-a.dp(24);
        stage.addView(sheet,lp);
        if(!opening)return;
        panel.setTranslationY(stage.getHeight()*.45f);
        panel.animate().translationY(0).setDuration(260).setInterpolator(EASE).start();
    }
    private void hideInfo() {
        if(sheet==null)return;
        View old=sheet,veil=shade;
        sheet=null;
        old.animate().translationY(old.getHeight()).setDuration(190).withEndAction(()->stage.removeView(old)).start();
        veil.animate().alpha(0).setDuration(190).withEndAction(()->stage.removeView(veil)).start();
    }

    private final class Photo extends View {
        final ImageView source;
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF start=new RectF(),frame=new RectF();
        final GestureDetector taps;
        final Pinch pinch;
        Bitmap bitmap;
        float progress,zoom=1,dx,dy;
        boolean multiple;
        ValueAnimator zoomAnimator;

        Photo(ImageView origin) {
            super(a);
            source=origin;
            if(origin!=null && origin.getDrawable() instanceof BitmapDrawable drawable)bitmap=drawable.getBitmap();
            setContentDescription(item.name);
            setOnClickListener(v->toggle());
            pinch=new Pinch(this) {
                @Override void scale(float total,float step,float x,float y) {
                    Photo.this.scale(zoom*step,x,y);
                }
            };
            taps=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e){return true;}
                @Override public boolean onSingleTapConfirmed(MotionEvent e){return performClick();}
                @Override public boolean onDoubleTap(MotionEvent e) {
                    zoomAnimator=ValueAnimator.ofFloat(zoom,zoom>1?1:2.5f);
                    float x=e.getX(),y=e.getY();
                    zoomAnimator.setDuration(230);
                    zoomAnimator.setInterpolator(EASE);
                    zoomAnimator.addUpdateListener(v->scale((float)v.getAnimatedValue(),x,y));
                    zoomAnimator.start();
                    return true;
                }
                @Override public boolean onScroll(MotionEvent start,MotionEvent end,float x,float y) {
                    if(zoom>1 && !pinch.active() && end.getPointerCount()==1) {
                        dx-=x;dy-=y;
                        clamp();
                        invalidate();
                    }
                    return true;
                }
                @Override public boolean onFling(MotionEvent start,MotionEvent end,float x,float y) {
                    if(!multiple && zoom==1 && Math.abs(y)>Math.abs(x) && Math.abs(y)>a.dp(260)) {
                        if(y>0)close(); else showInfo();
                    }
                    return true;
                }
            });
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            if(closing)return true;
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                multiple=false;
                if(zoomAnimator!=null)zoomAnimator.cancel();
            }
            if(event.getPointerCount()>1)multiple=true;
            pinch.accept(event);
            taps.onTouchEvent(event);
            return true;
        }
        void locate() {
            start.setEmpty();
            if(source==null || !source.isShown())return;
            int[] here=new int[2],there=new int[2];
            getLocationOnScreen(here);source.getLocationOnScreen(there);
            float x=there[0]-here[0],y=there[1]-here[1];
            start.set(x,y,x+source.getWidth(),y+source.getHeight());
        }
        void scale(float value,float x,float y) {
            float next=Math.min(6,Math.max(1,value));
            dx+=(x-getWidth()*.5f-dx)*(1-next/zoom);
            dy+=(y-getHeight()*.5f-dy)*(1-next/zoom);
            zoom=next;
            clamp();
            invalidate();
        }
        float fit() {
            return Math.min((float)getWidth()/bitmap.getWidth(),(float)getHeight()/bitmap.getHeight());
        }
        void clamp() {
            if(bitmap==null)return;
            float scale=fit()*zoom;
            float x=Math.max(0,(bitmap.getWidth()*scale-getWidth())*.5f);
            float y=Math.max(0,(bitmap.getHeight()*scale-getHeight())*.5f);
            dx=Math.max(-x,Math.min(x,dx));dy=Math.max(-y,Math.min(y,dy));
        }
        @Override protected void onDraw(Canvas c) {
            c.drawARGB(Math.round(progress*255),7,8,9);
            if(bitmap==null)return;
            clamp();
            float t=progress,rest=1-t;
            float x=getWidth()*.5f+dx,y=getHeight()*.5f+dy,scale=fit()*zoom;
            if(!start.isEmpty()) {
                float crop=Math.max(start.width()/bitmap.getWidth(),start.height()/bitmap.getHeight());
                x=x*t+start.centerX()*rest;
                y=y*t+start.centerY()*rest;
                scale=scale*t+crop*rest;
                c.clipRect(start.left*rest,start.top*rest,start.right*rest+getWidth()*t,start.bottom*rest+getHeight()*t);
            }
            float w=bitmap.getWidth()*scale*.5f,h=bitmap.getHeight()*scale*.5f;
            frame.set(x-w,y-h,x+w,y+h);
            c.drawBitmap(bitmap,null,frame,paint);
        }
    }
}
