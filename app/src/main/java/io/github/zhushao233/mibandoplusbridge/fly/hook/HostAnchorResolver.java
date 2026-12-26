// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves the host roles the bridge needs. A role is never guessed from a partial match. */
final class HostAnchorResolver {
    static final int CANDIDATE_STORE_LIMIT = 32;
    private static final int CANDIDATE_LOG_LIMIT = 8;
    static final String WEATHER = "weather";
    static final String DEVICE_CARD = "deviceCard";
    static final String DEVICE_TAB_LIST = "deviceTabList";
    static final String DEVICE_ROW = "deviceRow";
    static final String FIND_PHONE = "findPhone";
    static final String FIND_ROW = "findRow";
    static final String MUSIC = "music";
    static final String SLEEP_DELETE = "sleepDelete";
    static final String SLEEP_STAT_REPLACE = "sleepStatReplace";
    static final String STEP_AGGREGATE = "stepAggregate";
    static final String HEALTH_IMPORT = "healthImport";
    static final String LOCK_CARD = "lockCard";
    static final String SLEEP_HOME = "sleepHome";
    static final String HOME_METRIC = "homeMetric";
    static final String NOTIFICATION_ACCESS = "notificationAccess";
    static final String DND = "dnd";
    static final String LOGIN_DEBUG = "loginDebug";
    static final String ACCOUNT_RESTORE = "accountRestore";
    static final String HEYTAP_CONTEXT = "heytapContext";
    static final String INSERT_SPORT = "insertSportHealthData";
    static final String SLEEP_SEGMENT = "sleepSegment";
    static final String PANEL_INIT = "panelInit";
    static final String PANEL_FUNCTION = "panelFunction";
    static final String DEVICE_IMAGE_WATCH = "deviceImageWatch";
    static final String WATCH_FACE = "watchFace";
    private static final List<String> ROLES = List.of(
            WEATHER, DEVICE_CARD, DEVICE_TAB_LIST, DEVICE_ROW, FIND_PHONE, FIND_ROW, MUSIC,
            SLEEP_DELETE, SLEEP_STAT_REPLACE, STEP_AGGREGATE, HEALTH_IMPORT,
            ACCOUNT_RESTORE, HEYTAP_CONTEXT, INSERT_SPORT, SLEEP_SEGMENT,
            LOCK_CARD, SLEEP_HOME, HOME_METRIC, NOTIFICATION_ACCESS, DND,
            LOGIN_DEBUG, PANEL_INIT, PANEL_FUNCTION, DEVICE_IMAGE_WATCH, WATCH_FACE);

    enum State { RESOLVED, MISSING, AMBIGUOUS }

    record Anchor(String role, State state, String confidence, String className, String member,
            String evidence, int candidates, List<String> candidateDetails) {
        Anchor {
            candidateDetails = candidateDetails == null
                    ? List.of() : List.copyOf(candidateDetails);
        }

        Anchor(String role, State state, String confidence, String className, String member,
                String evidence, int candidates) {
            this(role, state, confidence, className, member, evidence, candidates, List.of());
        }

        String logLine() {
            StringBuilder line = new StringBuilder("HOST_MAP_ANCHOR role=").append(role)
                    .append(" state=").append(state)
                    .append(" confidence=").append(confidence);
            if (className != null && !className.isBlank()) line.append(" class=").append(className);
            if (member != null && !member.isBlank()) line.append(" method=").append(member);
            if (state == State.AMBIGUOUS) {
                line.append(" candidates=").append(candidates);
                if (!candidateDetails.isEmpty()) {
                    line.append(" details=[");
                    int limit = Math.min(CANDIDATE_LOG_LIMIT, candidateDetails.size());
                    for (int i = 0; i < limit; i++) {
                        if (i > 0) line.append(',');
                        line.append(shortText(candidateDetails.get(i)));
                    }
                    if (candidateDetails.size() > limit) line.append(",...");
                    line.append(']');
                }
            }
            if (evidence != null && !evidence.isBlank()) line.append(" evidence=").append(evidence);
            return line.toString();
        }

        private static String shortText(String value) {
            if (value == null) return "";
            String compact = value.replace(',', ';').replace(']', ')');
            return compact.length() <= 180 ? compact : compact.substring(0, 177) + "...";
        }
    }

    private static final String WALLET = "com.heytap.health.wallet.utils.j";
    private static final String DIRECT_ACCOUNT = "u0.b";
    private static final String DIRECT_ACCOUNT_6133 = "qg.a";
    private static final String INTERNAL = "com.heytap.health.account.impl.InternalImpl";
    private static final String ACCOUNT = "com.heytap.health.account.impl.manager.o";
    private static final String TOURIST = "com.heytap.health.base.tourist.TouristHelper";
    private static final String SPORT_API = "com.heytap.databaseengine.api.SportHealthDataAPI";
    private static final String SPORT_INTERFACE =
            "com.heytap.databaseengine.api.ISportHealthDataAPI";
    private static final String LEGACY_CONTEXT = "com.heytap.databaseengine.apiv2._HeytapHealth";
    private static final String SLEEP = "com.heytap.databaseengine.model.Sleep";
    private static final String PANEL_MODEL =
            "com.heytap.health.linkage.ui.DeviceDetailsViewModel";
    private static final String PANEL_ACTIVITY =
            "com.heytap.health.linkage.ui.DeviceDetailsPanelActivity";
    private static final String WATCH = "com.heytap.health.watchpair.view.WatchView";
    private static final String WATCH_FACE_ITEM =
            "com.heytap.health.linkage.ui.DeviceWatchFaceItem";
    private static final String WATCH_FACE_ADAPTER =
            "com.heytap.health.device.tab.watchface.WatchFaceAdapter";
    private static final String WATCH_FACE_ADAPTER_6132 =
            "com.heytap.health.linkage.ui.DeviceWatchFaceAdapter";
    private static final String WATCH_FACE_ROW_6132 = "zv.b0";
    private static final String SLEEP_CARD = "com.heytap.health.main.card.SleepCard";
    private static final String SLEEP_CARD_SERVICE =
            "com.heytap.health.sleep.service.homecard.SleepCardServiceImpl";
    private static final String SLEEP_TIME_CARD =
            "com.heytap.health.sleep.service.homecard.SleepTimeHomeCard";
    private static final String SLEEP_SCORE_CARD =
            "com.heytap.health.sleep.service.homecard.SleepScoreHomeCard";
    private static final String SLEEP_LAW_CARD =
            "com.heytap.health.sleep.service.homecard.SleepLawHomeCard";
    private static final String INSERT ="com.heytap.databaseengine.option.DataInsertOption";
    private static final String MUSIC_MANAGER =
            "com.heytap.health.watch.music.control.MusicControlManager";
    private static final String MUSIC_MANAGER_6117 =
            "com.heytap.health.watch.music.control.r";
    private static final String MUSIC_MANAGER_6133 =
            "com.heytap.health.watch.music.control.s";

    private HostAnchorResolver() {}

    static List<String> roleNames() {
        return ROLES;
    }

    static Map<String, Anchor> resolve(HostDexLookup index) {
        Map<String, Anchor> anchors = new LinkedHashMap<>();
        anchors.put(ACCOUNT_RESTORE, accountRestore(index));
        anchors.put(HEYTAP_CONTEXT, heytapContext(index));
        anchors.put(INSERT_SPORT, insertSport(index));
        anchors.put(SLEEP_SEGMENT, sleepSegment(index));
        anchors.put(PANEL_INIT, panelInit(index));
        anchors.put(PANEL_FUNCTION, panelFunction(index));
        anchors.put(DEVICE_IMAGE_WATCH, deviceImageWatch(index));
        anchors.put(WATCH_FACE, watchFace(index));
        anchors.put(WEATHER, knownClass(WEATHER, index,
                "com.heytap.weather.service.WeatherCloud2",
                "com.heytap.weather.service.f",
                "com.heytap.weather.service.h"));
        anchors.put(DEVICE_CARD, knownClass(DEVICE_CARD, index,
                "com.heytap.health.device.tab.controller.DeviceTabAdapterController",
                "com.heytap.health.device.tab.bean.WearableDevice"));
        anchors.put(DEVICE_TAB_LIST, knownClass(DEVICE_TAB_LIST, index,
                "com.heytap.health.device.tab.bean.WearableDevice",
                "com.heytap.health.device.tab.controller.DeviceTabAdapterController"));
        anchors.put(DEVICE_ROW, wearableRow(index));
        anchors.put(FIND_PHONE, knownClass(FIND_PHONE, index,
                "com.heytap.health.watch.commonsync.util.FindPhoneUtil", "ne0.d",
                "com.heytap.health.watch.commonsync.messagehandler.FindPhoneHandler",
                "com.heytap.health.watch.commonsync.messagehandler.g"));
        anchors.put(FIND_ROW, findRow(index));
        anchors.put(MUSIC, music(index));
        anchors.put(SLEEP_DELETE, sleepDelete(index));
        anchors.put(SLEEP_STAT_REPLACE, knownClass(SLEEP_STAT_REPLACE, index,
                "com.heytap.databaseengineservice.store.stat.SleepStatProcess"));
        anchors.put(STEP_AGGREGATE, knownClass(STEP_AGGREGATE, index,
                "com.heytap.databaseengineservice.store.stat.SportDataStatProcess",
                "com.heytap.databaseengineservice.store.l"));
        anchors.put(HEALTH_IMPORT, knownClass(HEALTH_IMPORT, index, SPORT_API));
        anchors.put(LOCK_CARD, knownClass(LOCK_CARD, index,
                "com.heytap.health.core.provider.adapter.open.SportDataAdapter",
                "com.heytap.health.core.provider.adapter.open.y"));
        anchors.put(SLEEP_HOME, sleepHome(index));
        anchors.put(HOME_METRIC, knownClass(HOME_METRIC, index,
                "com.heytap.health.main.card.common.HealthBaseCard", "mz.c",
                "com.heytap.health.main.viewmodel.StepCardViewModel"));
        anchors.put(NOTIFICATION_ACCESS, notificationAccess(index));
        anchors.put(DND, resolved(DND, "fallback", "", "", "module-broadcast"));
        anchors.put(LOGIN_DEBUG, resolved(LOGIN_DEBUG, "fallback", "", "",
                "framework-activity-process-hooks"));
        return anchors;
    }

    private static Anchor accountRestore(HostDexLookup index) {
        String wallet = "()Lcom/heytap/health/account/internal/IInternal;";
        String getAccount = "()Lcom/heytap/health/account/impl/manager/o;";
        String directAccount = "()Lcom/heytap/health/account/IAccount;";
        String getSsoid = "()Ljava/lang/String;";
        boolean walletOk = index.hasMethod(WALLET, "b", wallet);
        boolean internalOk = index.hasMethod(INTERNAL, "getAccount", getAccount);
        boolean ssoidOk = index.hasMethod(ACCOUNT, "getSsoid", getSsoid);
        if (walletOk && internalOk && ssoidOk) {
            return resolved(ACCOUNT_RESTORE, "signature", WALLET, "b()", "wallet-internal-account");
        }
        if (index.hasMethod(DIRECT_ACCOUNT, "p", directAccount) && ssoidOk) {
            return resolved(ACCOUNT_RESTORE, "signature", DIRECT_ACCOUNT, "p()",
                    "direct-internal-account");
        }
        if (index.hasMethod(DIRECT_ACCOUNT_6133, "h", directAccount) && ssoidOk) {
            return resolved(ACCOUNT_RESTORE, "signature", DIRECT_ACCOUNT_6133, "h()",
                    "direct-account-6133");
        }
        if (index.hasMethod(TOURIST, "getIsInTouristMode", "()Z")
                && index.hasMethod(TOURIST, "setIsInTouristMode", "(Z)V")) {
            return resolved(ACCOUNT_RESTORE, "signature", TOURIST,
                    "getIsInTouristMode()/setIsInTouristMode(Z)", "legacy-tourist");
        }
        return missing(ACCOUNT_RESTORE, "account-restore-classes wallet=" + walletOk
                + ",internal=" + internalOk + ",ssoid=" + ssoidOk
                + ",direct6133=" + index.hasMethod(DIRECT_ACCOUNT_6133, "h", directAccount));
    }

    private static Anchor heytapContext(HostDexLookup index) {
        if (index.hasField("ya.a", "INSTANCE", "Lya/a;")
                && index.hasField("ya.a", "common", "Lya/c;")
                && index.hasMethod("ya.c", "getApplicationContext",
                        "()Landroid/content/Context;")) {
            return resolved(HEYTAP_CONTEXT, "signature", "ya.a",
                    "common.getApplicationContext()", "database-common-context");
        }
        HostDexIndex.HostClass api = index.hostClass(SPORT_API);
        if (api != null) {
            String holderType = api.fields.get("mApiHolder");
            String holder = typeName(holderType);
            if (!holder.isEmpty()) {
                HostDexIndex.HostClass holderClass = index.hostClass(holder);
                if (holderClass != null) {
                    for (Map.Entry<String, String> field : holderClass.fields.entrySet()) {
                        if ("Landroid/content/Context;".equals(field.getValue())) {
                            return resolved(HEYTAP_CONTEXT, "signature", SPORT_API,
                                    "mApiHolder." + field.getKey(), "api-holder-context");
                        }
                    }
                }
            }
        }
        if (index.hasClass(LEGACY_CONTEXT)) {
            return resolved(HEYTAP_CONTEXT, "signature", LEGACY_CONTEXT, "context-fields",
                    "legacy-heytap-context");
        }
        return missing(HEYTAP_CONTEXT, "context-holder");
    }

    private static Anchor sleepDelete(HostDexLookup index) {
        String manager = "com.heytap.databaseengineservice.OIHealthManager";
        String descriptor = "(Lcom/heytap/databaseengine/option/DataDeleteOption;"
                + "Lcom/heytap/databaseengine/callback/IDataOperateListener;)V";
        if (index.hasMethod(manager, "deleteSportHealthData", descriptor)) {
            return resolved(SLEEP_DELETE, "signature", manager,
                    "deleteSportHealthData(DataDeleteOption,IDataOperateListener)",
                    "database-service-entry");
        }
        return knownClass(SLEEP_DELETE, index,
                "com.heytap.databaseengineservice.store.j",
                "com.heytap.databaseengineservice.store.SportDataStore");
    }

    private static Anchor insertSport(HostDexLookup index) {
        String descriptor = "(L" + INSERT.replace('.', '/') + ";)Lio/reactivex/rxjava3/core/Observable;";
        if (index.hasMethod(SPORT_API, "insertSportHealthData", descriptor)) {
            return resolved(INSERT_SPORT, "signature", SPORT_API,
                    "insertSportHealthData(DataInsertOption)", "public-api");
        }
        if (index.hasMethod(SPORT_INTERFACE, "insertSportHealthData", descriptor)) {
            return resolved(INSERT_SPORT, "signature", SPORT_INTERFACE,
                    "insertSportHealthData(DataInsertOption)", "interface");
        }
        return missing(INSERT_SPORT, "insert-method");
    }

    private static Anchor sleepSegment(HostDexLookup index) {
        HostDexIndex.HostClass sleep = index.hostClass(SLEEP);
        if (sleep == null) return missing(SLEEP_SEGMENT, "sleep-class");
        boolean setters = has(sleep, "setStartTimestamp", "(J)V")
                && has(sleep, "setEndTimestamp", "(J)V")
                && has(sleep, "setSleepState", "(I)V")
                && has(sleep, "setDataVersion", "(I)V");
        boolean getters = has(sleep, "getStartTimestamp", "()J")
                && has(sleep, "getEndTimestamp", "()J")
                && has(sleep, "getSleepState", "()I")
                && has(sleep, "getDataVersion", "()I");
        if (setters && getters) {
            return resolved(SLEEP_SEGMENT, "signature", SLEEP,
                    "start/end/state/version", "sleep-row-model");
        }
        return missing(SLEEP_SEGMENT, "sleep-row-members");
    }

    private static Anchor panelInit(HostDexLookup index) {
        HostDexIndex.HostClass panel = index.hostClass(PANEL_MODEL);
        if (panel == null) return missing(PANEL_INIT, "panel-model");
        if (has(panel, "initData",
                "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ZZ)V")) {
            return resolved(PANEL_INIT, "literal", PANEL_MODEL, "initData", "legacy-panel-init");
        }
        if (has(panel, "u", "(Ljava/lang/String;ZZ)Landroidx/lifecycle/MutableLiveData;")) {
            return resolved(PANEL_INIT, "signature", PANEL_MODEL, "u(String,boolean,boolean)",
                    "renamed-panel-load");
        }
        if (has(panel, "s", "(Ljava/lang/String;ZZ)Landroidx/lifecycle/MutableLiveData;")) {
            return resolved(PANEL_INIT, "signature", PANEL_MODEL, "s(String,boolean,boolean)",
                    "modern-panel-state-row");
        }
        return missing(PANEL_INIT, "panel-init-method");
    }

    private static Anchor panelFunction(HostDexLookup index) {
        HostDexIndex.HostClass panel = index.hostClass(PANEL_ACTIVITY);
        if (panel == null) return missing(PANEL_FUNCTION, "panel-activity");
        if (has(panel, "showNewFunctionItem", "()Z") || has(panel, "showNewFunctionItem", "()V")) {
            return resolved(PANEL_FUNCTION, "literal", PANEL_ACTIVITY, "showNewFunctionItem",
                    "legacy-panel-function");
        }
        if (has(panel, "s6", "(Ljava/util/List;)V")) {
            return resolved(PANEL_FUNCTION, "signature", PANEL_ACTIVITY, "s6(List)",
                    "modern-panel-watchface-filter");
        }
        int candidates = 0;
        for (HostDexIndex.MethodSig method : panel.methods) {
            if ("()Z".equals(method.descriptor())) candidates++;
        }
        return missing(PANEL_FUNCTION, "legacy-method-removed; boolean-queries=" + candidates);
    }

    private static Anchor deviceImageWatch(HostDexLookup index) {
        HostDexIndex.HostClass watch = index.hostClass(WATCH);
        if (watch == null) return missing(DEVICE_IMAGE_WATCH, "watch-view");
        if (has(watch, "updateId", "(Z)V") && has(watch, "setBlackFaceView", "()V")) {
            return resolved(DEVICE_IMAGE_WATCH, "signature", WATCH,
                    "updateId(Z)/setBlackFaceView()", "legacy-watch-view");
        }
        if (has(watch, "f", "(Z)V") && has(watch, "setFaceViewVisibility", "(I)V")) {
            return resolved(DEVICE_IMAGE_WATCH, "signature", WATCH,
                    "f(Z)/setFaceViewVisibility(I)", "renamed-watch-view");
        }
        return missing(DEVICE_IMAGE_WATCH, "watch-view-methods");
    }

    private static Anchor watchFace(HostDexLookup index) {
        HostDexIndex.HostClass item = index.hostClass(WATCH_FACE_ITEM);
        if (item != null && has(item, "initData", "(Ljava/util/Map;)V")) {
            return resolved(WATCH_FACE, "literal", WATCH_FACE_ITEM, "initData(Map)",
                    "legacy-watch-face-item");
        }
        if (index.hasClass(WATCH_FACE_ADAPTER_6132) || index.hasClass(WATCH_FACE_ROW_6132)) {
            String className = index.hasClass(WATCH_FACE_ADAPTER_6132)
                    ? WATCH_FACE_ADAPTER_6132 : WATCH_FACE_ROW_6132;
            return resolved(WATCH_FACE, "exact", className, "e(List)",
                    "modern-watch-face-adapter");
        }
        return missing(WATCH_FACE, "legacy-row-removed; adapter="
                + index.hasClass(WATCH_FACE_ADAPTER));
    }

    private static Anchor sleepHome(HostDexLookup index) {
        if (index.hasClass(SLEEP_CARD)) {
            return resolved(SLEEP_HOME, "exact", SLEEP_CARD, "", "class-present");
        }
        if (index.hasClass(SLEEP_TIME_CARD)) {
            return resolved(SLEEP_HOME, "exact", SLEEP_TIME_CARD, "e",
                    "modern-home-card");
        }
        if (index.hasClass(SLEEP_SCORE_CARD)) {
            return resolved(SLEEP_HOME, "exact", SLEEP_SCORE_CARD, "d",
                    "modern-home-card");
        }
        if (index.hasClass(SLEEP_LAW_CARD)) {
            return resolved(SLEEP_HOME, "exact", SLEEP_LAW_CARD, "e",
                    "modern-home-card");
        }
        return missing(SLEEP_HOME, "legacy-card-removed; service="
                + index.hasClass(SLEEP_CARD_SERVICE)
                + ",card=" + index.hasClass(SLEEP_TIME_CARD));
    }

    private static Anchor knownClass(String role, HostDexLookup index, String... classes) {
        for (String name : classes) {
            if (!name.isBlank() && index.hasClass(name)) {
                return resolved(role, "exact", name, "", "class-present");
            }
        }
        return missing(role, "classes=" + String.join(",", classes));
    }

    private static Anchor notificationAccess(HostDexLookup index) {
        String legacy = "com.heytap.health.watch.notification.NotificationListenerUtil";
        if (index.hasClass(legacy)) {
            return resolved(NOTIFICATION_ACCESS, "exact", legacy,
                    "isNotificationListenerEnabled()/runNotificationService()/stopNotificationService()",
                    "legacy-listener-util");
        }
        for (String name : new String[]{
                "com.heytap.health.watch.notification.x0",
                "com.heytap.health.watch.notification.y0",
                "com.heytap.health.watch.notification.w0"}) {
            if (index.hasMethod(name, "b", "(Landroid/content/Context;)Z")
                    && index.hasMethod(name, "f", "(Landroid/content/Context;)V")
                    && index.hasMethod(name, "g", "(Landroid/content/Context;)V")) {
                return resolved(NOTIFICATION_ACCESS, "signature", name,
                        "b(Context)/f(Context)/g(Context)", "listener-utility-contract");
            }
        }
        return knownClass(NOTIFICATION_ACCESS, index,
                "com.heytap.health.watch.notification.HealthNotificationRegisterCenter",
                "com.heytap.health.watch.notification.d0");
    }

    private static Anchor music(HostDexLookup index) {
        if (index.hasClass(MUSIC_MANAGER)) {
            return resolved(MUSIC, "exact", MUSIC_MANAGER, "", "class-present");
        }
        List<String> matches = new java.util.ArrayList<>();
        for (String name : new String[]{MUSIC_MANAGER_6117, MUSIC_MANAGER_6133}) {
            String descriptor = "L" + name.replace('.', '/') + ";";
            if (index.hasField(name, "INSTANCE", descriptor)
                    && index.hasMethod(name, "getInterestingStatus",
                    "(Landroid/util/ArraySet;)V")) {
                matches.add(name);
            }
        }
        if (matches.size() == 1) {
            return resolved(MUSIC, "signature", matches.get(0), "getInterestingStatus(ArraySet)",
                    "music-manager-contract");
        }
        if (matches.size() > 1) {
            return new Anchor(MUSIC, State.AMBIGUOUS, "signature", null, null,
                    "music-managers=" + matches.size(), matches.size(), limited(matches));
        }
        return missing(MUSIC, "music-manager-contract");
    }

    private static Anchor wearableRow(HostDexLookup index) {
        List<String> rows = index.wearableClasses();
        if (rows.isEmpty()) return missing(DEVICE_ROW, "wearable-prefix");
        String known = "com.heytap.health.device.tab.bean.WearableDevice";
        if (rows.contains(known)) {
            return resolved(DEVICE_ROW, "exact", known, "wearable-row",
                    "wearable-classes=" + rows.size());
        }
        if (rows.size() == 1) {
            return resolved(DEVICE_ROW, "signature", rows.get(0), "wearable-row",
                    "wearable-classes=1");
        }
        return new Anchor(DEVICE_ROW, State.AMBIGUOUS, "signature", null, "wearable-row",
                "wearable-classes=" + rows.size(), rows.size(), limited(rows));
    }

    private static Anchor findRow(HostDexLookup index) {
        String legacy = "com.heytap.health.device.tab.itemview.wearable.MenuFindDeviceItem";
        String legacy6117 = "com.heytap.health.device.tab.itemview.wearable.f0";
        if (index.hasClass(legacy)) {
            return resolved(FIND_ROW, "exact", legacy, "itemClick", "legacy-find-row");
        }
        if (index.hasClass(legacy6117)) {
            return resolved(FIND_ROW, "exact", legacy6117, "J", "renamed-find-row");
        }

        List<String> rows = index.wearableClasses();
        if (rows.isEmpty()) return missing(FIND_ROW, "wearable-prefix");
        List<String> named = rows.stream()
                .filter(name -> simpleName(name).toLowerCase(java.util.Locale.ROOT).contains("find"))
                .toList();
        if (named.size() == 1) {
            String className = named.get(0);
            String member = clickMember(index, className);
            if (!member.isEmpty()) {
                return resolved(FIND_ROW, "signature", className, member,
                        "find-row-name; wearable-classes=" + rows.size());
            }
            return missing(FIND_ROW, "find-row-name-without-click; class=" + className);
        }
        if (named.size() > 1) {
            return new Anchor(FIND_ROW, State.AMBIGUOUS, "signature", null, null,
                    "find-row-names=" + named.size(), named.size(), limited(named));
        }

        List<String> clickable = new java.util.ArrayList<>();
        String clickMember = null;
        for (String className : rows) {
            String member = clickMember(index, className);
            if (member.isEmpty()) continue;
            clickable.add(className);
            clickMember = member;
        }
        if (clickable.size() == 1) {
            return resolved(FIND_ROW, "signature", clickable.get(0), clickMember,
                    "unique-click-row; wearable-classes=" + rows.size());
        }
        if (clickable.size() > 1) {
            return new Anchor(FIND_ROW, State.AMBIGUOUS, "signature", null, null,
                    "click-rows=" + clickable.size(), clickable.size(), limited(clickable));
        }
        return missing(FIND_ROW, "find-row-name-and-click-method");
    }

    private static String clickMember(HostDexLookup index, String className) {
        HostDexIndex.HostClass row = index.hostClass(className);
        if (row == null) return "";
        for (HostDexIndex.MethodSig method : row.methods) {
            if ("itemClick".equals(method.name())) return "itemClick";
        }
        for (HostDexIndex.MethodSig method : row.methods) {
            if ("J".equals(method.name())) return "J";
        }
        return "";
    }

    private static String simpleName(String className) {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    private static List<String> limited(List<String> values) {
        int count = Math.min(CANDIDATE_STORE_LIMIT, values.size());
        return List.copyOf(values.subList(0, count));
    }

    private static boolean has(HostDexIndex.HostClass host, String name, String descriptor) {
        for (HostDexIndex.MethodSig method : host.methods) {
            if (method.name().equals(name) && method.descriptor().equals(descriptor)) return true;
        }
        return false;
    }

    private static String typeName(String descriptor) {
        if (descriptor == null || descriptor.length() < 2) return "";
        if (descriptor.charAt(0) != 'L' || descriptor.charAt(descriptor.length() - 1) != ';') {
            return "";
        }
        return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
    }

    private static Anchor resolved(String role, String confidence, String className,
            String member, String evidence) {
        return new Anchor(role, State.RESOLVED, confidence, className, member, evidence, 0);
    }

    private static Anchor missing(String role, String evidence) {
        return new Anchor(role, State.MISSING, "none", null, null, evidence, 0);
    }
}
