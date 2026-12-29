/*
    Copyright © 2009 Rafał Rzepecki <divided.mind@gmail.com>

    This file is part of Hunky Punk.

    Hunky Punk is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Hunky Punk is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with Hunky Punk.  If not, see <http://www.gnu.org/licenses/>.
*/

package org.andglkmod.hunkypunk;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.regex.Pattern;

import org.andglkmod.glk.Utils;
import org.andglkmod.hunkypunk.HunkyPunk.Games;
import org.andglkmod.ifdb.IFDb;

import android.Manifest;
import android.app.Activity;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnCancelListener;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.ListFragment;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;

public class GamesList extends AppCompatActivity {
    private static final String GAMES_LIST_FRAGMENT_TAG = "games_list_fragment";
    private static final String ARG_CHECK_UPGRADE = "check_upgrade";

    private static final String[] PROJECTION = {
            Games._ID,
            Games.IFID,
            Games.TITLE,
            Games.AUTHOR,
            Games.PATH
    };

    protected static final String[] BEGINNER_GAMES = {
            "https://www.ifarchive.org/if-archive/games/zcode/905.z5",
            "https://www.ifarchive.org/if-archive/games/zcode/Advent.z5",
            "https://www.ifarchive.org/if-archive/games/zcode/awaken.z5",
            "https://www.ifarchive.org/if-archive/games/zcode/dreamhold.z8",
            "https://www.ifarchive.org/if-archive/games/zcode/LostPig.z8",
            "https://www.ifarchive.org/if-archive/games/zcode/shade.z5",
            "https://www.ifarchive.org/if-archive/games/tads/indigo.t3",
            "https://www.ifarchive.org/if-archive/games/competition98/tads/plant/plant.gam",
            "https://www.ifarchive.org/if-archive/games/zcode/Bronze.zblorb",
            "https://www.ifarchive.org/if-archive/games/zcode/theatre.z5",
            "https://storage.googleapis.com/google-code-archive-downloads/v2/code.google.com/hunkypunk/uu1.gam"
    };

    protected static final String TAG = "HunkyPunk";

    private void requestStoragePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            // Android 6.0-10 - Use traditional storage permissions for legacy compatibility
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
            }
        }
        // For Android 11+ (API 30+), we use Storage Access Framework and app-specific storage
        // For Android < 6.0, permissions are granted at install time
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 1) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // Permission granted, refresh the view
                refreshGamesList();
            } else {
                // Permission denied, inform user that app uses app-specific storage
                Toast.makeText(this,
                        "Storage permission denied. The app will use app-specific storage. " +
                                "Use 'Add Games' button to import game files.",
                        Toast.LENGTH_LONG).show();
                refreshGamesList();
            }
        }
    }

    private void refreshGamesList() {
        Fragment fragment = getSupportFragmentManager().findFragmentByTag(GAMES_LIST_FRAGMENT_TAG);
        if (fragment instanceof GamesListFragment) {
            ((GamesListFragment) fragment).verifyIfDirectory(this);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Handle storage permissions based on Android version
        requestStoragePermissions();

        setDefaultKeyMode(DEFAULT_KEYS_SEARCH_LOCAL);

        EdgeToEdgeHelper.enable(this, false);
        setContentView(R.layout.games_list);
        Toolbar toolbar = findViewById(R.id.appbar);
        setSupportActionBar(toolbar);
        EdgeToEdgeHelper.applyInsets(
                findViewById(R.id.games_list_root),
                toolbar,
                findViewById(R.id.games_list_fragment));

        boolean checkUpgrade = false;
        SharedPreferences sharedPreferences = getSharedPreferences("shortcutPrefs", MODE_PRIVATE);
        SharedPreferences sharedShortcuts = getSharedPreferences("shortcuts", MODE_PRIVATE);
        SharedPreferences sharedShortcutIDs = getSharedPreferences("shortcutIDs", MODE_PRIVATE);

        if (sharedPreferences.getBoolean("firstStart", true)) {
            SharedPreferences.Editor prefEditor = sharedPreferences.edit();
            SharedPreferences.Editor shortcutEditor = sharedShortcuts.edit();
            SharedPreferences.Editor shortcutIDEditor = sharedShortcutIDs.edit();

            String[] defaults = new String[]{"look", "examine", "take", "inventory", "ask", "drop", "tell", "again", "open", "close", "give", "show"};
            ArrayList<String> list = new ArrayList<String>();
            for (int i = 0; i < defaults.length; i++)
                list.add(defaults[i]);
            Collections.sort(list);

            for (int i = 0; i < list.size(); i++) {
                // Append a space to the stored command so default shortcuts include a trailing space
                shortcutEditor.putString(list.get(i), list.get(i) + " ");
                shortcutIDEditor.putString(i + "", list.get(i));
            }
            prefEditor.putBoolean("firstStart", false);
            shortcutIDEditor.commit();
            shortcutEditor.commit();
            prefEditor.commit();
        } else if (sharedPreferences.getBoolean("performUpgrade", true)) {
            checkUpgrade = true;
        }

        if (savedInstanceState == null) {
            GamesListFragment fragment = new GamesListFragment();
            Bundle args = new Bundle();
            args.putBoolean(ARG_CHECK_UPGRADE, checkUpgrade);
            fragment.setArguments(args);
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.games_list_fragment, fragment, GAMES_LIST_FRAGMENT_TAG)
                    .commit();
        }
    }

    public static void copyFileOrDirectory(String srcDir, String dstDir) {
        try {
            File src = new File(srcDir);
            if (!src.exists()) {
                return; // Source doesn't exist, nothing to copy
            }

            File dst = new File(dstDir, src.getName());

            if (src.isDirectory()) {
                // Create destination directory if it doesn't exist
                if (!dst.exists() && !dst.mkdirs()) {
                    throw new IOException("Failed to create directory: " + dst.getAbsolutePath());
                }

                String files[] = src.list();
                if (files != null) {
                    int filesLength = files.length;
                    for (int i = 0; i < filesLength; i++) {
                        String src1 = (new File(src, files[i]).getPath());
                        String dst1 = dst.getPath();
                        copyFileOrDirectory(src1, dst1);
                    }
                }
            } else {
                copyFile(src, dst);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void copyFile(File sourceFile, File destFile) throws IOException {
        if (!destFile.getParentFile().exists())
            destFile.getParentFile().mkdirs();

        if (!destFile.exists()) {
            destFile.createNewFile();
        }

        FileChannel source = null;
        FileChannel destination = null;

        try {
            source = new FileInputStream(sourceFile).getChannel();
            destination = new FileOutputStream(destFile).getChannel();
            destination.transferFrom(source, 0, source.size());
        } finally {
            if (source != null) {
                source.close();
            }
            if (destination != null) {
                destination.close();
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        Intent intent;
        switch (item.getNumericShortcut()) {
            case '1':
                intent = new Intent(this, PreferencesActivity.class);
                startActivity(intent);
                return true;
            case '2':
                try {
                    DialogBuilder.showAboutDialog(this);
                } catch (NameNotFoundException e) {
                    e.printStackTrace();
                }
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public static class GamesListFragment extends ListFragment
            implements OnClickListener, LoaderManager.LoaderCallbacks<Cursor> {
        private static final int GAMES_LOADER_ID = 0;

        private StorageManager mScanner;
        private final Handler mHandler = new Handler(Looper.getMainLooper()) {
            @Override
            public void handleMessage(@NonNull Message msg) {
                switch (msg.what) {
                    case StorageManager.DONE:
                        startLookup();
                        break;
                }
            }
        };

        private ProgressDialog progressDialog;
        private Thread downloadThread;
        protected boolean downloadCancelled;
        private SimpleCursorAdapter adapter;
        private boolean mUpgradeChecked;

        @Override
        public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                                 @Nullable Bundle savedInstanceState) {
            return inflater.inflate(R.layout.fragment_games_list, container, false);
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);

            Context context = requireContext();

            // Initialize StorageManager with crash guard for AssertionError
            try {
                mScanner = StorageManager.getInstance(context);
                mScanner.setHandler(mHandler);
            } catch (AssertionError ae) {
                Log.w(TAG, "AssertionError initializing StorageManager, skipping storage scan", ae);
                mScanner = null;
            }
            if (mScanner != null) {
                mScanner.checkExisting();
            } else {
                Log.w(TAG, "mScanner is null, skipping checkExisting()");
            }

            /** This part creates the list of Ifs */
            adapter = new SimpleCursorAdapter(context, android.R.layout.simple_list_item_2, null,
                    new String[]{Games.TITLE, Games.AUTHOR}, new int[]{android.R.id.text1, android.R.id.text2}, 0);
            setListAdapter(adapter);

            view.findViewById(R.id.go_to_ifdb).setOnClickListener(this);
            view.findViewById(R.id.go_to_prefs).setOnClickListener(this);
            view.findViewById(R.id.download_preselected).setOnClickListener(this);
            view.findViewById(R.id.add_games_button).setOnClickListener(this);

            LoaderManager.getInstance(this).initLoader(GAMES_LOADER_ID, null, this);
        }

        @Override
        public void onResume() {
            super.onResume();
            verifyIfDirectory(requireContext());
        }

        @NonNull
        @Override
        public Loader<Cursor> onCreateLoader(int id, @Nullable Bundle args) {
            return new CursorLoader(
                    requireContext(),
                    Games.CONTENT_URI,
                    PROJECTION,
                    Games.PATH + " IS NOT NULL",
                    null,
                    null
            );
        }

        @Override
        public void onLoadFinished(@NonNull Loader<Cursor> loader, Cursor data) {
            adapter.swapCursor(data);
            Context context = getContext();
            if (context == null) {
                return;
            }
            if (!mUpgradeChecked) {
                mUpgradeChecked = true;
                Bundle args = getArguments();
                if (args != null && args.getBoolean(ARG_CHECK_UPGRADE, false)) {
                    performUpgrade(context);
                }
            }
            updateEmptyStateAndCleanDb(context);
        }

        @Override
        public void onLoaderReset(@NonNull Loader<Cursor> loader) {
            adapter.swapCursor(null);
        }

        private void performUpgrade(Context context) {
            SharedPreferences sharedPreferences = context.getSharedPreferences("shortcutPrefs", Context.MODE_PRIVATE);
            if (!sharedPreferences.getBoolean("performUpgrade", true)) {
                return;
            }
            SharedPreferences.Editor prefEditor = sharedPreferences.edit();

            File old = Paths.oldAppDirectory();
            if (old.exists() && !old.getPath().equals(Paths.appDirectory(context).getPath())) {
                //copy covers
                String oldCovers = new File(old, "covers").getPath();
                File oldCoversFile = new File(oldCovers);
                if (oldCoversFile.exists()) {
                    // Ensure the destination directory exists
                    File coverParent = Paths.coverDirectory(context).getParentFile();
                    if (!coverParent.exists() && !coverParent.mkdirs()) {
                        Log.w("GamesList", "Failed to create covers directory: " + coverParent.getAbsolutePath());
                    } else {
                        copyFileOrDirectory(oldCovers, coverParent.getPath());
                    }
                }

                //copy existing games with state data
                for (int i = 0; i < adapter.getCount(); i++) {
                    Cursor c = (Cursor) adapter.getItem(i);
                    String ifid = c.getString(1);
                    String gamepath = c.getString(4);
                    File oldgame = Paths.oldGameStateDir(gamepath, ifid);
                    File newgame = Paths.gameStateDir(context, gamepath, ifid);
                    File newsavegames = new File(newgame, "savegames");
                    if (oldgame.exists() && !newsavegames.exists()) {
                        copyFileOrDirectory(oldgame.getPath(), newgame.getParentFile().getPath());
                    }
                }
            }

            prefEditor.putBoolean("performUpgrade", false);
            prefEditor.commit();
        }

        void verifyIfDirectory(Context c) {
            updateEmptyStateAndCleanDb(c);
            /** helps to refresh the View, when come back from preferences */
            startScan();
        }

        private void updateEmptyStateAndCleanDb(Context c) {
            View root = getView();
            if (root != null) {
                if (Paths.isIfDirectoryValid(c)) {
                    root.findViewById(R.id.go_to_prefs).setVisibility(View.INVISIBLE);
                    root.findViewById(R.id.go_to_prefs_msg).setVisibility(View.INVISIBLE);
                    root.findViewById(R.id.go_to_ifdb).setVisibility(View.VISIBLE);
                    root.findViewById(R.id.go_to_ifdb_msg).setVisibility(View.VISIBLE);
                    root.findViewById(R.id.download_preselected).setVisibility(View.VISIBLE);
                } else {
                    root.findViewById(R.id.go_to_prefs).setVisibility(View.VISIBLE);
                    root.findViewById(R.id.go_to_prefs_msg).setVisibility(View.VISIBLE);
                    root.findViewById(R.id.go_to_ifdb).setVisibility(View.INVISIBLE);
                    root.findViewById(R.id.go_to_ifdb_msg).setVisibility(View.INVISIBLE);
                    root.findViewById(R.id.download_preselected).setVisibility(View.INVISIBLE);
                }
            }

            /** deletes all Ifs, which are not in the current Path, in other words, it delets the
             * Ifs from the older Directory*/
            if (adapter != null) {
                DatabaseHelper mOpenHelper = new DatabaseHelper(c);
                SQLiteDatabase db = mOpenHelper.getWritableDatabase();
                for (int i = 0; i < adapter.getCount(); i++) {
                    Cursor cur = (Cursor) adapter.getItem(i);
                    if (!Pattern.matches(".*" + Paths.ifDirectory(c) + ".*", cur.getString(4))) {
                        db.execSQL("delete from games where ifid = '" + cur.getString(1) + "'");
                    }
                }
                db.close();
            }
        }

        @Override
        public void onListItemClick(@NonNull ListView l, @NonNull View v, int position, long id) {
            /** the id is not equal to the position, cause of the list is alphabetical sorted.
             * We create an array, where the positions match the ids */

            long ifIDs[] = new long[requireListAdapter().getCount()];//array for the right order of the ifIDs (non-alphabetical order)

            /** matching id of each IF to the position in ListView*/
            for (int j = 0; j < requireListAdapter().getCount(); j++) {
                ifIDs[j] = getListView().getItemIdAtPosition(j);
            }

            Intent i = new Intent(Intent.ACTION_VIEW, Games.uriOfId(id), requireContext(), GameDetails.class);
            i.putExtra("position", position); //commit the position of the clicked item
            i.putExtra("ifIDs", ifIDs); //commiting the array, where the positions matches the ids
            startActivity(i);
        }

        private void startScan() {
            if (mScanner != null && !mScanner.alreadyScanning) {
                mScanner.startScan();
            }
        }

        private void startLookup() {
            Activity activity = getActivity();
            if (activity == null) {
                return;
            }
            IFDb ifdb = IFDb.getInstance(activity.getContentResolver());
            ifdb.startLookup(activity, new Handler(Looper.getMainLooper()) {
                @Override
                public void handleMessage(@NonNull Message msg) {
                    Context context = getContext();
                    if (context != null) {
                        Toast.makeText(context, R.string.ifdb_connection_error, Toast.LENGTH_LONG).show();
                    }
                }
            });
        }

        @Override
        public void onClick(View v) {
            int id = v.getId();
            if (id == R.id.go_to_ifdb) {
                startActivity(new Intent(Intent.ACTION_DEFAULT, Uri.parse("http://ifdb.tads.org")));
            } else if (id == R.id.download_preselected) {
                downloadPreselected();
            } else if (id == R.id.go_to_prefs) {
                startActivity(new Intent(requireContext(), PreferencesActivity.class));
            } else if (id == R.id.add_games_button) {
                openDocumentPicker();
            }
        }

        private void openDocumentPicker() {
            Intent intent = new Intent(requireContext(), DocumentPickerActivity.class);
            startActivity(intent);
        }

        private void downloadPreselected() {
            downloadCancelled = false;

            final Activity activity = requireActivity();
            progressDialog = new ProgressDialog(activity);
            progressDialog.setTitle(R.string.please_wait);
            progressDialog.setMessage(getString(R.string.downloading_stories));
            progressDialog.setCancelable(true);
            progressDialog.setOnCancelListener(
                    new OnCancelListener() {
                        @Override
                        public void onCancel(DialogInterface dialog) {
                            synchronized (downloadThread) {
                                downloadCancelled = true;
                            }
                            downloadThread.interrupt();
                        }
                    }
            );
            progressDialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
            progressDialog.setMax(BEGINNER_GAMES.length);
            progressDialog.show();

            final Context c = activity.getApplicationContext();
            downloadThread = new Thread() {
                @Override
                public void run() {
                    int i = 0;
                    for (String s : BEGINNER_GAMES) {
                        synchronized (this) {
                            if (downloadCancelled)
                                return;
                        }
                        try {
                            final URL u = new URL(s);
                            final String fileName = Uri.parse(s).getLastPathSegment();
                            Utils.copyStream(u.openStream(), new FileOutputStream(new File(Paths.ifDirectory(c), fileName)));
                        } catch (MalformedURLException e) {
                            Log.e(TAG, "malformed URL when fetching " + s, e);
                        } catch (FileNotFoundException e) {
                            Log.e(TAG, "file not found when fetching " + s, e);
                        } catch (IOException e) {
                            Log.e(TAG, "I/O error when fetching " + s, e);
                        }
                        progressDialog.setProgress(++i);
                    }

                    try {
                        if (mScanner != null) {
                            mScanner.scan(Paths.ifDirectory(c));
                        }
                        IFDb.getInstance(c.getContentResolver()).lookupGames(c);
                    } catch (IOException e) {
                        Log.e(TAG, "I/O error when fetching metadata", e);
                    }

                    progressDialog.dismiss();
                }
            };

            downloadThread.start();
        }
    }
}
