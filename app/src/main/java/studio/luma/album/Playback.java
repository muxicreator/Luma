package studio.luma.album;

import android.app.Dialog;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import studio.luma.album.Library.Item;
import static studio.luma.album.Screen.*;
import static studio.luma.album.R.string.*;

final class Playback {
    final MainActivity a;
    final List<Item> playlist;
    final Dialog dialog;
    final FrameLayout stage;
    final TextView position,caption,toggle;
    final Handler timer=new Handler(Looper.getMainLooper());
    int index,sequence;
    boolean paused,started;
    VideoView video;
    long due,remaining;
    Playback(MainActivity host,String title,List<Item> items) {
        a=host; playlist=new ArrayList<>(items);
        dialog=new Dialog(a,android.R.style.Theme_Material_NoActionBar);
        LinearLayout root=a.box(false);
        root.setBackgroundColor(0xff090a0b);
        FrameLayout safe=new FrameLayout(a);
        safe.setFitsSystemWindows(true);
        safe.setBackgroundColor(0xff090a0b);
        safe.addView(root,new FrameLayout.LayoutParams(BOTH,BOTH));
        a.pad(root,16,12);
        LinearLayout top=a.box(true);
        a.add(top,a.text(title,19,WHITE,true),0,WRAP,1);
        a.add(top,a.button(R.drawable.ic_close,dismiss,WHITE,dialog::dismiss),48,48,0);
        root.addView(top);
        position=a.text("",14,0xffbebfc2,false); a.pad(position,0,14);root.addView(position);
        stage=new FrameLayout(a);
        a.add(root,stage,BOTH,0,1);
        caption=a.text("",15,WHITE,false); caption.setMaxLines(2);
        a.pad(caption,0,14); root.addView(caption);
        LinearLayout bar=a.box(true);
        a.add(bar,a.action(a.s(previous),false,()->show(Math.max(0,index-1))),0,WRAP,1);
        a.gap(bar,8);
        toggle=a.action(a.s(hold),true,this::toggle);
        a.add(bar,toggle,0,WRAP,1);
        a.gap(bar,8);
        a.add(bar,a.action(a.s(next),false,()->show(index+1)),0,WRAP,1);
        for(int j=0;j<bar.getChildCount();j++)if(bar.getChildAt(j) instanceof TextView control) {
            a.shape(control,control==toggle?WHITE:0xff26272a,24);
            control.setTextColor(control==toggle?Color.BLACK:WHITE);
        }
        root.addView(bar);
        dialog.setContentView(safe);
        dialog.getWindow().getDecorView().setSystemUiVisibility(0);
        dialog.setOnDismissListener(d->{clear(); if(a.playback==this)a.playback=null;});
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    void clear() {
        sequence++;
        timer.removeCallbacksAndMessages(null);
        if(video!=null){video.stopPlayback();video=null;}
        stage.removeAllViews();
    }
    void show(int pos) {
        clear();
        if(!dialog.isShowing()) dialog.show();
        index=pos;
        if(index>=playlist.size()) {
            position.setText(a.s(finished)); caption.setText(a.s(finished_count,playlist.size()));
            toggle.setText(again);
            stage.addView(a.art(),new FrameLayout.LayoutParams(BOTH,BOTH));
            return;
        }
        paused=false; started=false; toggle.setText(hold);
        int ticket=sequence;
        Item i=playlist.get(index);
        position.setText(a.s(slide_position,pos+1,playlist.size(),i.day.substring(0,10),i.video?"   ▶":""));
        caption.setText(!i.caption.isEmpty()?i.caption:!i.note.isEmpty()?i.note:i.labels);
        if(i.video) {
            VideoView view=new VideoView(a);
            video=view;
            stage.addView(view,new FrameLayout.LayoutParams(BOTH,BOTH,Gravity.CENTER));
            view.setOnPreparedListener(mp->{
                if(ticket!=sequence)return;
                mp.setVolume(0,0);
                view.seekTo(Math.max(0,mp.getDuration()/2-3000));
                start(6000);
            });
            view.setOnCompletionListener(mp->{if(ticket==sequence && !paused)show(index+1);});
            view.setOnErrorListener((mp,w,e)->{if(ticket==sequence)fail();return true;});
            view.setVideoURI(i.uri);
            view.setOnClickListener(v->toggle());
        } else {
            ImageView picture=new ImageView(a);
            picture.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stage.addView(picture,new FrameLayout.LayoutParams(BOTH,BOTH));
            picture.setOnClickListener(v->toggle());
            a.images.execute(()->{
                try {
                    Bitmap b=a.db.thumb(i,1440);
                    a.runOnUiThread(()->{
                        if(ticket!=sequence)return;
                        picture.setImageBitmap(b);
                        picture.setAlpha(0f);
                        picture.animate().alpha(1f).setDuration(340).start();
                        start(3300);
                    });
                } catch(Exception e){a.runOnUiThread(()->{if(ticket==sequence)fail();});}
            });
        }
    }
    void fail(){caption.setText(story_failed);start(2400);}
    void start(long time) {
        started=true; remaining=time;
        if(paused)return;
        if(video!=null) video.start();
        due=SystemClock.uptimeMillis()+remaining;
        timer.removeCallbacksAndMessages(null);
        timer.postDelayed(()->show(index+1),remaining);
    }
    void toggle() {
        if(index>=playlist.size()) {show(0);return;}
        paused=!paused;
        toggle.setText(paused?resume_story:hold);
        if(!started)return;
        if(paused){
            remaining=Math.max(200,due-SystemClock.uptimeMillis());
            timer.removeCallbacksAndMessages(null);
            if(video!=null)video.pause();
        } else start(remaining);
    }
}
