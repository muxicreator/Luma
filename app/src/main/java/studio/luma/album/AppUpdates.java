package studio.luma.album;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.provider.Settings;
import android.text.format.Formatter;
import android.widget.ProgressBar;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.concurrent.*;
import static studio.luma.album.R.string.*;
import studio.luma.album.UpdateFeed.Release;

final class AppUpdates {
    private final MainActivity host;
    private final PackageInfo current;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private Future<?> task;
    private boolean manual,waitingForSettings;
    private int generation;
    private File pending;

    AppUpdates(MainActivity host) {
        this.host=host;
        current=UpdateFeed.installed(host);
        worker.execute(()->{
            File[] files=new File(host.getCacheDir(),"updates").listFiles();
            if(files!=null)for(File file:files)file.delete();
        });
    }

    void resume() {
        if(waitingForSettings) {
            waitingForSettings=false;
            if(host.getPackageManager().canRequestPackageInstalls())install();
            else host.toast(host.s(update_allow));
            return;
        }
        long elapsed=System.currentTimeMillis()-host.prefs.getLong("updateAttempt",0);
        if((elapsed<0 || elapsed>=TimeUnit.DAYS.toMillis(1)) && task==null && dialog==null)start(false);
    }

    void check() {
        if(dialog!=null)return;
        manual=true;
        if(task==null)start(true);
        show(new AlertDialog.Builder(host).setMessage(update_checking)
            .setNegativeButton(cancel,(d,b)->cancelTask()).setOnCancelListener(d->cancelTask()));
    }

    private void start(boolean requested) {
        manual=requested;
        host.prefs.edit().putLong("updateAttempt",System.currentTimeMillis()).apply();
        int ticket=++generation;
        task=worker.submit(()->{
            try {
                Release release=UpdateFeed.latest();
                host.runOnUiThread(()->checked(ticket,release));
            } catch(Exception error) {
                host.runOnUiThread(()->checked(ticket,null));
            }
        });
    }

    private void checked(int ticket,Release release) {
        if(!finishTask(ticket) || !host.active)return;
        if(release==null) {
            if(manual)failure(update_failed,this::check);
        } else if(!release.newerThan(current.getLongVersionCode())) {
            if(manual)host.toast(host.s(update_current,current.versionName));
        } else if(manual || (host.hasWindowFocus() && host.prefs.getInt("updateSkipped",0)!=release.code())) {
            String info=host.s(update_info,current.versionName,Formatter.formatShortFileSize(host,release.bytes()));
            if(!release.notes().isEmpty())info+="\n\n"+release.notes();
            show(new AlertDialog.Builder(host).setTitle(host.s(update_available,release.name()))
                .setMessage(info).setPositiveButton(update_download,(d,b)->download(release))
                .setNegativeButton(update_later,null).setNeutralButton(update_skip,(d,b)->
                    host.prefs.edit().putInt("updateSkipped",release.code()).apply()));
        }
    }

    private void download(Release release) {
        ProgressBar progress=new ProgressBar(host,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        int margin=host.dp(24);
        progress.setPadding(margin,margin,margin,0);
        show(new AlertDialog.Builder(host).setTitle(host.s(update_progress,release.name()))
            .setView(progress)
            .setNegativeButton(cancel,(d,b)->cancelTask()).setOnCancelListener(d->cancelTask()));
        int ticket=++generation;
        task=worker.submit(()->{
            try {
                File apk=UpdateFeed.download(host.getApplicationContext(),release,percent->
                    host.runOnUiThread(()->{
                        if(ticket!=generation || dialog==null)return;
                        progress.setProgress(percent);
                        if(percent==100)dialog.setTitle(update_verify);
                    }));
                host.runOnUiThread(()->{
                    if(!finishTask(ticket))return;
                    pending=apk;
                    show(new AlertDialog.Builder(host).setTitle(host.s(update_ready,release.name()))
                        .setPositiveButton(update_install,(d,b)->install()).setNegativeButton(cancel,null));
                });
            } catch(Exception error) {
                host.runOnUiThread(()->{
                    if(finishTask(ticket))failure(error instanceof SecurityException?update_bad:update_download_failed,
                        ()->download(release));
                });
            }
        });
    }

    private void install() {
        try {
            if(pending==null || !pending.isFile())throw new ActivityNotFoundException();
            if(!host.getPackageManager().canRequestPackageInstalls()) {
                show(new AlertDialog.Builder(host).setMessage(update_allow).setNegativeButton(cancel,null)
                    .setPositiveButton(update_settings,(d,b)->{
                        try {
                            host.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:"+host.getPackageName())));
                            waitingForSettings=true;
                        } catch(ActivityNotFoundException | SecurityException error) {
                            host.toast(host.s(update_install_failed));
                        }
                    }));
                return;
            }
            Uri uri=FileProvider.getUriForFile(host,host.getPackageName()+".updates",pending);
            host.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch(ActivityNotFoundException | SecurityException | IllegalArgumentException error) {
            host.toast(host.s(update_install_failed));
        }
    }

    private void failure(int message,Runnable retry) {
        show(new AlertDialog.Builder(host).setMessage(message).setNegativeButton(cancel,null)
            .setPositiveButton(update_retry,(d,b)->{
                dialog=null;
                retry.run();
            }));
    }

    private void show(AlertDialog.Builder builder) {
        dialog=builder.setOnDismissListener(d->{ if(dialog==d)dialog=null; }).show();
    }

    private void cancelTask() {
        generation++;
        if(task!=null)task.cancel(true);
        task=null;
    }

    private boolean finishTask(int ticket) {
        if(ticket!=generation || host.isDestroyed() || host.isFinishing())return false;
        task=null;
        if(dialog!=null)dialog.dismiss();
        dialog=null;
        return true;
    }

    void close() {
        cancelTask();
        worker.shutdownNow();
        if(dialog!=null)dialog.dismiss();
    }
}
