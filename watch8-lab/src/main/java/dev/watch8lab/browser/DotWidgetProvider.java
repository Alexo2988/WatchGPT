package dev.watch8lab.browser;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** A static home-screen Dot bubble: one explicit tap opens the foreground call UI. */
public final class DotWidgetProvider extends AppWidgetProvider {
    static final String ACTION_CALL="dev.watch8lab.browser.phone.action.WIDGET_CALL";
    @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){
        for(int id:ids){
            Intent intent=new Intent(context,BrowserActivity.class).setAction(ACTION_CALL)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap=PendingIntent.getActivity(context,id,intent,
                PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
            RemoteViews view=new RemoteViews(context.getPackageName(),R.layout.dot_widget);
            view.setOnClickPendingIntent(R.id.dot_widget_root,tap);
            manager.updateAppWidget(id,view);
        }
    }
    @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,android.os.Bundle options){
        onUpdate(c,m,new int[]{id});
    }
}
