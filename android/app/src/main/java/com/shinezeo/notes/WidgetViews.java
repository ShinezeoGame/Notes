package com.shinezeo.notes;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.format.DateFormat;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Date;
import org.json.JSONArray;
import org.json.JSONObject;

/** Contenu des widgets de l'écran d'accueil (raccourcis, tâches, ordinateurs), refait après chaque changement. */
final class WidgetViews {

    static final String EXTRA_LIST = "com.shinezeo.notes.widget.LIST";
    static final String EXTRA_TASK = "com.shinezeo.notes.widget.TASK";
    static final String EXTRA_COMPUTER = "com.shinezeo.notes.widget.COMPUTER";
    private static final int MAX_TASKS = 12;
    private static final int MAX_COMPUTERS = 4;
    /** Hauteur d'un ordinateur (dp) dans le widget « Allumer l'ordinateur ». */
    private static final int COMPUTER_HEIGHT = 60;
    /** Widget « Allumer l'ordinateur » plus étroit : sans le bouton « Allumer » / « Éteindre » (place du nom). */
    private static final int ACTION_MIN_WIDTH = 230;
    /** Couleurs fixes du widget « Allumer l'ordinateur » : pastille « allumé » (vert), démarrage ou extinction (ambre). */
    private static final int COLOR_ON = 0xFF22C55E;
    private static final int COLOR_BUSY = 0xFFF2A848;
    /** État d'un ordinateur plus ancien : heure de la vérification affichée. */
    private static final long STALE_MS = 20 * 60_000L;
    /** Message (signal envoyé, refus…) affiché tant que l'état n'a pas été relu, au plus ce délai. */
    private static final long MESSAGE_MS = 10 * 60_000L;
    /** Largeur d'un raccourci (dp) : au-delà de la largeur du widget, les derniers sont masqués. */
    private static final int SHORTCUT_WIDTH = 64;
    private static final int[] SLOTS = { R.id.sc_slot1, R.id.sc_slot2, R.id.sc_slot3, R.id.sc_slot4, R.id.sc_slot5, R.id.sc_slot6 };
    private static final int[] ICONS = { R.id.sc_icon1, R.id.sc_icon2, R.id.sc_icon3, R.id.sc_icon4, R.id.sc_icon5, R.id.sc_icon6 };
    private static final int[] LABELS = { R.id.sc_label1, R.id.sc_label2, R.id.sc_label3, R.id.sc_label4, R.id.sc_label5, R.id.sc_label6 };

    private interface Builder {
        RemoteViews build(Context context, Bundle options);
    }

    private WidgetViews() {}

    static void updateAll(Context context) {
        updateShortcuts(context);
        updateTasks(context);
        updateWake(context);
        updateSeerr(context);
    }

    static void updateSeerr(Context context) {
        update(context, SeerrWidget.class, WidgetViews::seerr);
    }

    static void updateShortcuts(Context context) {
        update(context, ShortcutsWidget.class, WidgetViews::shortcuts);
    }

    static void updateTasks(Context context) {
        update(context, TasksWidget.class, WidgetViews::tasks);
    }

    static void updateWake(Context context) {
        update(context, WakeWidget.class, WidgetViews::wake);
    }

    /** Widgets de ce type posés sur l'écran d'accueil. */
    static int[] placed(Context context, Class<?> provider) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, provider));
    }

    private static void update(Context context, Class<?> provider, Builder builder) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : placed(context, provider)) manager.updateAppWidget(id, builder.build(context, manager.getAppWidgetOptions(id)));
    }

    // ---------- Raccourcis ----------

    static RemoteViews shortcuts(Context context, Bundle options) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget_shortcuts);
        JSONArray list = WidgetStore.shortcuts(context);
        int width = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) : 0;
        int fit = width > 0 ? Math.max(1, width / SHORTCUT_WIDTH) : SLOTS.length;
        int count = Math.min(Math.min(list.length(), fit), SLOTS.length);
        WidgetTheme theme = WidgetTheme.of(context);
        if (theme != null) WidgetTheme.background(rv, R.id.sc_root, theme.bg);
        for (int i = 0; i < SLOTS.length; i++) {
            JSONObject s = i < count ? list.optJSONObject(i) : null;
            if (s == null) {
                rv.setViewVisibility(SLOTS[i], View.GONE);
                continue;
            }
            String label = s.optString("label", "");
            rv.setViewVisibility(SLOTS[i], View.VISIBLE);
            rv.setImageViewResource(ICONS[i], icon(s.optString("icon", "")));
            rv.setTextViewText(LABELS[i], label);
            rv.setContentDescription(SLOTS[i], label);
            rv.setOnClickPendingIntent(SLOTS[i], open(context, s.optString("url", "#/"), 100 + i));
            if (theme != null) {
                WidgetTheme.background(rv, ICONS[i], theme.tile);
                WidgetTheme.icon(rv, ICONS[i], theme.icon);
                rv.setTextColor(LABELS[i], theme.text);
            }
        }
        return rv;
    }

    /** Icône d'un raccourci (nom envoyé par l'application). */
    static int icon(String name) {
        switch (name) {
            case "new_page":
                return R.drawable.ic_w_new_page;
            case "notes":
                return R.drawable.ic_w_notes;
            case "agenda":
                return R.drawable.ic_w_agenda;
            case "papers":
                return R.drawable.ic_w_papers;
            case "camera":
                return R.drawable.ic_w_camera;
            case "pdf":
                return R.drawable.ic_w_pdf;
            case "home":
                return R.drawable.ic_w_home;
            case "cameras":
                return R.drawable.ic_w_cameras;
            case "homelab":
                return R.drawable.ic_w_homelab;
            case "tasks":
                return R.drawable.ic_w_tasks;
            case "computer":
                return R.drawable.ic_w_computer;
            case "media":
                return R.drawable.ic_w_media;
            default:
                return R.drawable.ic_w_dashboard;
        }
    }

    // ---------- Tâches ----------

    static RemoteViews tasks(Context context, Bundle options) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget_tasks);
        rv.removeAllViews(R.id.tk_list);
        WidgetTheme theme = WidgetTheme.of(context);
        if (theme != null) {
            WidgetTheme.background(rv, R.id.tk_root, theme.bg);
            WidgetTheme.icon(rv, R.id.tk_icon, theme.icon);
            WidgetTheme.icon(rv, R.id.tk_refresh, theme.icon);
            WidgetTheme.background(rv, R.id.tk_add, theme.tile);
            WidgetTheme.icon(rv, R.id.tk_add, theme.icon);
            rv.setTextColor(R.id.tk_title, theme.text);
            rv.setTextColor(R.id.tk_empty, theme.muted);
        }
        rv.setOnClickPendingIntent(R.id.tk_title_bar, open(context, "#/", 200));
        rv.setOnClickPendingIntent(R.id.tk_refresh, broadcast(context, TasksWidget.class, TasksWidget.ACTION_REFRESH, "refresh"));
        rv.setContentDescription(R.id.tk_refresh, WidgetStore.tr(context, "Actualiser", "Refresh"));
        JSONObject list = WidgetStore.currentList(context);
        if (list == null) {
            rv.setTextViewText(R.id.tk_title, WidgetStore.tr(context, "Tâches", "Tasks"));
            rv.setViewVisibility(R.id.tk_add, View.GONE);
            String text = WidgetStore.hasData(context)
                ? WidgetStore.tr(context, "Ajoutez une liste « Tâches » à l’accueil d’Ostal.", "Add a “Tasks” list to Ostal’s home.")
                : WidgetStore.tr(context, "Ouvrez Ostal une fois pour afficher vos tâches.", "Open Ostal once to show your tasks.");
            showMessage(rv, R.id.tk_list, R.id.tk_empty, text);
            rv.setOnClickPendingIntent(R.id.tk_empty, open(context, "#/", 201));
            return rv;
        }
        String listId = list.optString("id");
        String title = list.optString("title", "").trim();
        rv.setTextViewText(R.id.tk_title, title.isEmpty() ? WidgetStore.tr(context, "Tâches", "Tasks") : title);
        rv.setViewVisibility(R.id.tk_add, View.VISIBLE);
        rv.setContentDescription(R.id.tk_add, WidgetStore.tr(context, "Ajouter une tâche", "Add a task"));
        Intent add = new Intent(context, TaskAddActivity.class)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(EXTRA_LIST, listId);
        rv.setOnClickPendingIntent(
            R.id.tk_add,
            PendingIntent.getActivity(context, 202, add, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
        );
        JSONArray items = list.optJSONArray("items");
        boolean hideDone = list.optBoolean("hideDone");
        int shown = 0;
        for (int i = 0; items != null && i < items.length() && shown < MAX_TASKS; i++) {
            JSONObject t = items.optJSONObject(i);
            if (t == null) continue;
            boolean done = t.optBoolean("done");
            if (done && hideDone) continue;
            String text = t.optString("text", "");
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_task);
            // Case : pleine et cochée, ou vide (fond et coche recolorés selon le thème).
            row.setInt(R.id.tk_check, "setBackgroundResource", done ? R.drawable.widget_check_box_on : R.drawable.widget_check_box_off);
            row.setImageViewResource(R.id.tk_check, done ? R.drawable.ic_w_check : android.R.color.transparent);
            if (theme != null) {
                WidgetTheme.background(row, R.id.tk_check, done ? theme.accent : theme.check);
                if (done) WidgetTheme.icon(row, R.id.tk_check, theme.onAccent);
                row.setTextColor(R.id.tk_text, theme.text);
                row.setTextColor(R.id.tk_text_done, theme.muted);
            }
            if (done) {
                SpannableString struck = new SpannableString(text);
                struck.setSpan(new StrikethroughSpan(), 0, struck.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                row.setTextViewText(R.id.tk_text_done, struck);
                row.setViewVisibility(R.id.tk_text_done, View.VISIBLE);
                row.setViewVisibility(R.id.tk_text, View.GONE);
            } else {
                row.setTextViewText(R.id.tk_text, text);
                row.setViewVisibility(R.id.tk_text, View.VISIBLE);
                row.setViewVisibility(R.id.tk_text_done, View.GONE);
            }
            row.setContentDescription(R.id.tk_row, (done ? WidgetStore.tr(context, "Faite : ", "Done: ") : WidgetStore.tr(context, "À faire : ", "To do: ")) + text);
            Intent toggle = new Intent(context, TasksWidget.class)
                .setAction(TasksWidget.ACTION_TOGGLE)
                // Adresse propre à chaque tâche : sinon Android confondrait les intentions de deux lignes.
                .setData(Uri.parse("ostal-widget://task/" + Uri.encode(listId) + "/" + Uri.encode(t.optString("id"))))
                .putExtra(EXTRA_LIST, listId)
                .putExtra(EXTRA_TASK, t.optString("id"));
            row.setOnClickPendingIntent(R.id.tk_row, PendingIntent.getBroadcast(context, 0, toggle, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            rv.addView(R.id.tk_list, row);
            shown++;
        }
        if (shown == 0) showMessage(rv, R.id.tk_list, R.id.tk_empty, WidgetStore.tr(context, "Rien à faire pour l’instant.", "Nothing to do for now."));
        else showList(rv, R.id.tk_list, R.id.tk_empty);
        return rv;
    }

    // ---------- Ordinateurs ----------

    static RemoteViews wake(Context context, Bundle options) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget_wake);
        rv.removeAllViews(R.id.wk_list);
        WidgetTheme theme = WidgetTheme.of(context);
        if (theme != null) {
            WidgetTheme.background(rv, R.id.wk_root, theme.bg);
            rv.setTextColor(R.id.wk_empty, theme.muted);
        }
        JSONArray computers = WidgetStore.data(context).optJSONArray("computers");
        String message = null;
        if (!WidgetStore.hasServer(context)) message = WidgetStore.tr(context, "Un serveur Ostal est nécessaire pour allumer un ordinateur.", "An Ostal server is needed to turn on a computer.");
        else if (computers == null || computers.length() == 0) message = WidgetStore.tr(context, "Réglez « Allumer un PC » sur l’accueil d’Ostal.", "Set up “Wake a PC” on Ostal’s home.");
        if (message != null) {
            showMessage(rv, R.id.wk_list, R.id.wk_empty, message);
            rv.setOnClickPendingIntent(R.id.wk_empty, open(context, "#/", 301));
            return rv;
        }
        // Couleurs : thème d'Ostal (ou choisies), sinon celles du téléphone (clair ou sombre).
        int tile = theme != null ? theme.tile : context.getColor(R.color.widget_tile);
        int text = theme != null ? theme.text : context.getColor(R.color.widget_text);
        int muted = theme != null ? theme.muted : context.getColor(R.color.widget_muted);
        int accent = theme != null ? theme.accent : context.getColor(R.color.widget_accent);
        int onAccent = theme != null ? theme.onAccent : context.getColor(R.color.widget_on_accent);
        // Sans barre de titre : autant d'ordinateurs que la hauteur du widget en permet (au moins un). Agrandi en carré
        // (étroit et haut) : un grand bouton au centre, pour le premier ordinateur.
        int width = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) : 0;
        int height = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) : 0;
        boolean big = width > 0 && width < 200 && height >= 100;
        boolean withAction = width == 0 || width >= ACTION_MIN_WIDTH;
        int fit = big ? 1 : height > 0 ? Math.max(1, (height - 12) / COMPUTER_HEIGHT) : MAX_COMPUTERS;
        for (int i = 0; i < computers.length() && i < Math.min(fit, MAX_COMPUTERS); i++) {
            JSONObject pc = computers.optJSONObject(i);
            if (pc == null) continue;
            String id = pc.optString("id");
            String name = pc.optString("name", "").trim();
            if (name.isEmpty()) name = WidgetStore.tr(context, "Ordinateur", "Computer");
            JSONObject state = WidgetStore.power(context, id);
            String phase = state.optString("phase");
            boolean busy = !phase.isEmpty();
            boolean known = state.has("online");
            boolean online = known && state.optBoolean("online") && !busy;
            boolean canOff = !state.has("canOff") || state.optBoolean("canOff");
            String status = powerLine(context, state);
            RemoteViews row = new RemoteViews(context.getPackageName(), big ? R.layout.widget_wake_big : R.layout.widget_wake_row);
            // Bouton : vert et lumineux (allumé), couleur d'accent (état inconnu : ordinateur réglé sans adresse IP),
            // discret (éteint) ; anneau qui tourne pendant le démarrage ou l'extinction.
            if (online) {
                row.setImageViewResource(R.id.wk_disc, R.drawable.widget_disc_on);
                row.setViewVisibility(R.id.wk_glow, View.VISIBLE);
                WidgetTheme.icon(row, R.id.wk_icon, 0xFFFFFFFF);
            } else if (!known && !busy) {
                WidgetTheme.icon(row, R.id.wk_disc, accent);
                WidgetTheme.icon(row, R.id.wk_icon, onAccent);
            } else {
                WidgetTheme.icon(row, R.id.wk_disc, tile);
                WidgetTheme.icon(row, R.id.wk_icon, busy ? COLOR_BUSY : text);
            }
            row.setViewVisibility(R.id.wk_spin, busy ? View.VISIBLE : View.GONE);
            // Pastille de l'état : verte (allumé), ambre (en cours), grise (éteint) ; aucune pour un message.
            boolean plain = !busy && known && !state.optBoolean("other") && !status.equals(state.optString("msg"));
            row.setViewVisibility(R.id.wk_dot, busy || plain ? View.VISIBLE : View.GONE);
            WidgetTheme.icon(row, R.id.wk_dot, busy ? COLOR_BUSY : online ? COLOR_ON : muted);
            row.setTextViewText(R.id.wk_name, name);
            row.setTextColor(R.id.wk_name, text);
            row.setTextViewText(R.id.wk_status, status);
            row.setTextColor(R.id.wk_status, muted);
            // Ce que fait un appui : « Allumer » (bouton plein), « Éteindre » (bouton discret) ; rien pendant un changement.
            String action = busy ? null : online ? (canOff ? WidgetStore.tr(context, "Éteindre", "Turn off") : null) : WidgetStore.tr(context, "Allumer", "Turn on");
            if (action != null && withAction && !big) {
                row.setViewVisibility(R.id.wk_action, View.VISIBLE);
                row.setTextViewText(R.id.wk_action, action);
                if (online) {
                    row.setInt(R.id.wk_action, "setBackgroundResource", R.drawable.widget_pill_soft);
                    if (theme != null) WidgetTheme.background(row, R.id.wk_action, tile);
                    row.setTextColor(R.id.wk_action, text);
                } else {
                    if (theme != null) WidgetTheme.background(row, R.id.wk_action, accent);
                    row.setTextColor(R.id.wk_action, onAccent);
                }
            }
            PendingIntent tap;
            if (busy) {
                // Démarrage ou extinction en cours : état relu.
                row.setContentDescription(R.id.wk_row, name + " : " + status);
                Intent check = new Intent(context, WakeWidget.class)
                    .setAction(WakeWidget.ACTION_CHECK)
                    .setData(Uri.parse("ostal-widget://check/" + Uri.encode(id)));
                tap = PendingIntent.getBroadcast(context, 0, check, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            } else if (online) {
                row.setContentDescription(R.id.wk_row, WidgetStore.tr(context, "Éteindre ", "Turn off ") + name + " : " + status);
                Intent ask = new Intent(context, PowerActivity.class)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .setData(Uri.parse("ostal-widget://off/" + Uri.encode(id)))
                    .putExtra(EXTRA_COMPUTER, id);
                tap = PendingIntent.getActivity(context, 0, ask, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            } else {
                row.setContentDescription(R.id.wk_row, WidgetStore.tr(context, "Allumer ", "Turn on ") + name + " : " + status);
                Intent wake = new Intent(context, WakeWidget.class)
                    .setAction(WakeWidget.ACTION_WAKE)
                    .setData(Uri.parse("ostal-widget://wake/" + Uri.encode(id)))
                    .putExtra(EXTRA_COMPUTER, id);
                tap = PendingIntent.getBroadcast(context, 0, wake, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            }
            row.setOnClickPendingIntent(R.id.wk_row, tap);
            rv.addView(R.id.wk_list, row);
        }
        showList(rv, R.id.wk_list, R.id.wk_empty);
        return rv;
    }

    /**
     * État affiché sous le nom d'un ordinateur, court (le bouton à côté dit ce que fait un appui) : démarrage, extinction,
     * dernier message, allumé ou éteint.
     */
    static String powerLine(Context context, JSONObject state) {
        long now = System.currentTimeMillis();
        String phase = state.optString("phase");
        if ("booting".equals(phase)) return WidgetStore.tr(context, "Démarrage…", "Starting…");
        if ("stopping".equals(phase)) return WidgetStore.tr(context, "Extinction…", "Turning off…");
        String msg = state.optString("msg");
        long msgAt = state.optLong("msgAt");
        boolean freshMsg = !msg.isEmpty() && now - msgAt < MESSAGE_MS;
        long checked = state.optLong("checked");
        if (freshMsg && msgAt >= checked) return msg;
        if (!state.has("online")) return freshMsg ? msg : WidgetStore.tr(context, "Prêt à allumer", "Ready to turn on");
        if (state.optBoolean("other")) return WidgetStore.tr(context, "Adresse IP prise par un autre appareil", "IP address taken by another device");
        String word = state.optBoolean("online") ? WidgetStore.tr(context, "Allumé", "On") : WidgetStore.tr(context, "Éteint", "Off");
        if (now - checked > STALE_MS) return word + WidgetStore.tr(context, " · vérifié à ", " · checked at ") + time(context, checked);
        return word;
    }

    private static String time(Context context, long at) {
        return DateFormat.getTimeFormat(context).format(new Date(at));
    }

    // ---------- Films et séries (Seerr) ----------

    private static final int MAX_REQUESTS = 6;
    /** Hauteur d'une demande (dp) et de la barre de recherche avec les marges : lignes affichées selon la hauteur. */
    private static final int REQUEST_HEIGHT = 34;
    private static final int SEARCH_BAR_HEIGHT = 62;

    static RemoteViews seerr(Context context, Bundle options) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget_seerr);
        rv.removeAllViews(R.id.sr_list);
        WidgetTheme theme = WidgetTheme.of(context);
        if (theme != null) {
            WidgetTheme.background(rv, R.id.sr_root, theme.bg);
            WidgetTheme.background(rv, R.id.sr_bar, theme.tile);
            WidgetTheme.icon(rv, R.id.sr_search_icon, theme.icon);
            WidgetTheme.icon(rv, R.id.sr_mic, theme.icon);
            rv.setTextColor(R.id.sr_hint, theme.muted);
            rv.setTextColor(R.id.sr_empty, theme.muted);
        }
        rv.setTextViewText(R.id.sr_hint, WidgetStore.tr(context, "Demander un film ou une série", "Request a movie or a show"));
        rv.setContentDescription(R.id.sr_bar, WidgetStore.tr(context, "Rechercher un film ou une série", "Search for a movie or a show"));
        rv.setContentDescription(R.id.sr_mic, WidgetStore.tr(context, "Dicter", "Speak"));
        rv.setOnClickPendingIntent(R.id.sr_bar, searchIntent(context, false, 400));
        rv.setOnClickPendingIntent(R.id.sr_mic, searchIntent(context, true, 401));
        int height = options != null ? options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) : 0;
        int fit = height > 0 ? Math.max(0, (height - SEARCH_BAR_HEIGHT) / REQUEST_HEIGHT) : 3;
        if (fit == 0) {
            // Widget d'une seule rangée : la barre de recherche seule.
            rv.setViewVisibility(R.id.sr_list, View.GONE);
            rv.setViewVisibility(R.id.sr_empty, View.GONE);
            return rv;
        }
        JSONObject data = WidgetStore.seerr(context);
        String state = data.optString("state", "");
        JSONArray requests = data.optJSONArray("requests");
        String message = null;
        if ("noServer".equals(state) || !WidgetStore.hasServer(context)) message = WidgetStore.tr(context, "Un serveur Ostal est nécessaire.", "An Ostal server is needed.");
        else if ("notConfigured".equals(state)) message = WidgetStore.tr(context, "Reliez Seerr dans Ostal : section Films et séries.", "Connect Seerr in Ostal: Movies & shows section.");
        else if (requests == null || requests.length() == 0) {
            message = state.isEmpty()
                ? WidgetStore.tr(context, "Ouvrez Ostal une fois pour afficher vos demandes.", "Open Ostal once to show your requests.")
                : WidgetStore.tr(context, "Vos demandes apparaîtront ici.", "Your requests will appear here.");
        }
        if (message != null) {
            showMessage(rv, R.id.sr_list, R.id.sr_empty, message);
            rv.setOnClickPendingIntent(R.id.sr_empty, open(context, "#/films", 402));
            return rv;
        }
        for (int i = 0; i < requests.length() && i < Math.min(fit, MAX_REQUESTS); i++) {
            JSONObject r = requests.optJSONObject(i);
            if (r == null) continue;
            String title = r.optString("title", "");
            String label = mediaState(context, r.optString("state", ""));
            RemoteViews row = new RemoteViews(context.getPackageName(), R.layout.widget_seerr_row);
            if (theme != null) {
                WidgetTheme.icon(row, R.id.sr_row_icon, theme.icon);
                row.setTextColor(R.id.sr_title, theme.text);
                row.setTextColor(R.id.sr_state, theme.icon);
            }
            row.setTextViewText(R.id.sr_title, title);
            row.setTextViewText(R.id.sr_state, label);
            row.setContentDescription(R.id.sr_row, label.isEmpty() ? title : title + " : " + label);
            row.setOnClickPendingIntent(R.id.sr_row, open(context, mediaUrl(r.optString("mediaType"), r.optInt("tmdbId")), 410 + i));
            rv.addView(R.id.sr_list, row);
        }
        showList(rv, R.id.sr_list, R.id.sr_empty);
        return rv;
    }

    private static PendingIntent searchIntent(Context context, boolean voice, int requestCode) {
        Intent intent = new Intent(context, SeerrSearchActivity.class)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra(SeerrSearchActivity.EXTRA_VOICE, voice);
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Fiche d'un film ou d'une série dans Ostal. */
    static String mediaUrl(String mediaType, int tmdbId) {
        return tmdbId > 0 ? ("tv".equals(mediaType) ? "#/films/serie/" : "#/films/film/") + tmdbId : "#/films";
    }

    /** État d'un film, d'une série ou d'une demande (mêmes mots que l'application). */
    static String mediaState(Context context, String state) {
        switch (state) {
            case "pending":
                return WidgetStore.tr(context, "Demandé", "Requested");
            case "waiting":
                return WidgetStore.tr(context, "En attente d’accord", "Awaiting approval");
            case "processing":
                return WidgetStore.tr(context, "En cours", "In progress");
            case "partial":
                return WidgetStore.tr(context, "En partie disponible", "Partly available");
            case "available":
                return WidgetStore.tr(context, "Disponible", "Available");
            case "declined":
                return WidgetStore.tr(context, "Refusée", "Declined");
            case "failed":
                return WidgetStore.tr(context, "Échec", "Failed");
            default:
                return "";
        }
    }

    // ---------- Outils ----------

    private static void showMessage(RemoteViews rv, int list, int empty, String text) {
        rv.setTextViewText(empty, text);
        rv.setViewVisibility(empty, View.VISIBLE);
        rv.setViewVisibility(list, View.GONE);
    }

    private static void showList(RemoteViews rv, int list, int empty) {
        rv.setViewVisibility(list, View.VISIBLE);
        rv.setViewVisibility(empty, View.GONE);
    }

    /** Ouvre Ostal sur une page (« #/agenda »…), comme une notification de rappel (voir RemindersPlugin). */
    static PendingIntent open(Context context, String url, int requestCode) {
        Intent intent = new Intent(context, MainActivity.class)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(ReminderNotifier.EXTRA_OPEN, url);
        return PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent broadcast(Context context, Class<?> provider, String action, String what) {
        Intent intent = new Intent(context, provider).setAction(action).setData(Uri.parse("ostal-widget://" + what));
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
