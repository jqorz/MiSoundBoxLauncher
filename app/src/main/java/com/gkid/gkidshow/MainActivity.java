package com.gkid.gkidshow;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Third-party app list. The stock launcher opens it when the "英语绘本" tile is
 * tapped (see AndroidManifest.xml); tapping a row starts that app, long-pressing
 * a row hands it to the system uninstaller (preinstalled apps only get a toast).
 */
public class MainActivity extends Activity {
    private static class AppItem {
        String packageName;
        CharSequence label;
        Drawable icon;
        boolean preinstalled;
    }

    private static final String[] PACKAGE_ACTIONS = {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED,
            Intent.ACTION_PACKAGE_CHANGED,
            "android.intent.action.PACKAGE_FULLY_REMOVED",
    };

    private final AppAdapter adapter = new AppAdapter();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Set<String> hidden = Collections.emptySet();
    private int loadGeneration;
    private boolean listening;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        hidden = new HashSet<>(Arrays.asList(getResources().getStringArray(R.array.hidden_apps)));

        final PackageManager pm = getPackageManager();
        ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(adapter);
        list.setEmptyView(findViewById(R.id.empty));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                startApp(pm.getLaunchIntentForPackage(adapter.getItem(position).packageName));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                uninstall(adapter.getItem(position));
                return true;
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // also picks up apps that were installed or uninstalled in the meantime
        reload();
        // and keeps doing so while the list is on screen, e.g. for an install over adb
        IntentFilter filter = new IntentFilter();
        for (String action : PACKAGE_ACTIONS) {
            filter.addAction(action);
        }
        filter.addDataScheme("package");
        registerReceiver(packageListener, filter);
        listening = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (listening) {
            unregisterReceiver(packageListener);
            listening = false;
        }
        handler.removeCallbacks(refresh);
    }

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            reload();
        }
    };

    private final BroadcastReceiver packageListener = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // one install produces several broadcasts; refresh once they have settled
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, 300);
        }
    };

    private void startApp(Intent launch) {
        if (launch == null) {
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (RuntimeException e) {
            // app was removed or refuses to start; nothing sensible to show on a speaker
        }
    }

    private void reload() {
        final PackageManager pm = getPackageManager();
        final String self = getPackageName();
        final Set<String> hide = hidden;
        final int generation = ++loadGeneration;
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<AppItem> items = loadApps(pm, self, hide);
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (generation == loadGeneration) {
                            adapter.setItems(items);
                        }
                    }
                });
            }
        }, "load-apps").start();
    }

    private void uninstall(AppItem item) {
        if (item.preinstalled) {
            // The system refuses to uninstall apps that came with the device (/vendor/app);
            // going through its uninstall screen only ends in "uninstall failed".
            Toast.makeText(this, getString(R.string.uninstall_blocked_toast, item.label), Toast.LENGTH_SHORT).show();
            return;
        }
        // Apps cannot uninstall each other silently, and the system installer shows its
        // own confirmation - a second one here would only mean two dialogs in a row.
        Intent uninstall = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + item.packageName));
        try {
            startActivity(uninstall);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.uninstall_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    /** Every launchable third-party app: user-installed ones plus the preinstalled ones under /vendor/app. */
    static List<AppItem> loadApps(PackageManager pm, String self, Set<String> hidden) {
        Intent launcher = new Intent(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);

        List<AppItem> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : resolved) {
            String pkg = ri.activityInfo.packageName;
            ApplicationInfo app = ri.activityInfo.applicationInfo;
            boolean preinstalled = (app.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean vendorApp = app.sourceDir != null && app.sourceDir.startsWith("/vendor/");
            if (pkg.equals(self) || hidden.contains(pkg) || !seen.add(pkg) || (preinstalled && !vendorApp)) {
                continue;
            }
            AppItem item = new AppItem();
            item.packageName = pkg;
            item.label = ri.loadLabel(pm);
            item.icon = ri.loadIcon(pm);
            item.preinstalled = preinstalled;
            items.add(item);
        }

        final Collator collator = Collator.getInstance(Locale.CHINA);
        Collections.sort(items, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return collator.compare(a.label.toString(), b.label.toString());
            }
        });
        return items;
    }

    private static class AppAdapter extends BaseAdapter {
        private List<AppItem> items = Collections.emptyList();

        void setItems(List<AppItem> items) {
            this.items = items;
            notifyDataSetChanged();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public AppItem getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                convertView = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_app, parent, false);
                holder = new ViewHolder();
                holder.icon = (ImageView) convertView.findViewById(R.id.app_icon);
                holder.label = (TextView) convertView.findViewById(R.id.app_label);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }
            AppItem item = getItem(position);
            holder.icon.setImageDrawable(item.icon);
            holder.label.setText(item.label);
            return convertView;
        }

        private static class ViewHolder {
            ImageView icon;
            TextView label;
        }
    }
}
