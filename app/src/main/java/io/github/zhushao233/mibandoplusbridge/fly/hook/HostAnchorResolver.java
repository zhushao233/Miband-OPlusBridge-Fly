// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Resolves the host roles the bridge needs. A role is never guessed from a partial match. */
final class HostAnchorResolver {
    static final String WEATHER = "weather";
    static final String DEVICE_CARD = "deviceCard";
    static final String DEVICE_TAB_LIST = "deviceTabList";
    static final String DEVICE_ROW = "deviceRow";
    static final String FIND_PHONE = "findPhone";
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
            WEATHER, DEVICE_CARD, DEVICE_TAB_LIST, DEVICE_ROW, FIND_PHONE, MUSIC,
            SLEEP_DELETE, SLEEP_STAT_REPLACE, STEP_AGGREGATE, HEALTH_IMPORT,
            ACCOUNT_RESTORE, HEYTAP_CONTEXT, INSERT_SPORT, SLEEP_SEGMENT,
            LOCK_CARD, SLEEP_HOME, HOME_METRIC, NOTIFICATION_ACCESS, DND,
            LOGIN_DEBUG, PANEL_INIT, PANEL_FUNCTION, DEVICE_IMAGE_WATCH, WATCH_FACE);

    enum State { RESOLVED, MISSING, AMBIGUOUS }

    record Anchor(String role, State state, String confidence, String className, String member,
            String evidence, int candidates) {
        String logLine() {
            StringBuilder line = new StringBuilder("HOST_MAP_ANCHOR role=").append(role)
                    .append(" state=").append(state)
                    .append(" confidence=").append(confidence);
            if (className != null && !className.isBlank()) line.append(" class=").append(className);
            if (member != null && !member.isBlank()) line.append(" method=").append(member);
            if (state == State.AMBIGUOUS) line.append(" candidates=").append(candidates);
            if (evidence != null && !evidence.isBlank()) line.append(" evidence=").append(evidence);
            return line.toString();
        }
    }

    private static final String WALLET = "com.heytap.health.wallet.utils.j";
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
    private static final String INSERT ="com.heytap.databaseengine.option.DataInsertOption";

    private HostAnchorResolver() {}

    static List<String> roleNames() {
        return ROLES;
    }

    static Map<String, Anchor> resolve(HostDexIndex index) {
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
                "com.heytap.weather.service.WeatherCloud2", "com.heytap.weather.service.h"));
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
        anchors.put(MUSIC, knownClass(MUSIC, index,
                "com.heytap.health.watch.music.control.MusicControlManager",
                "com.heytap.health.watch.music.control.r",
                "com.heytap.health.watch.music.control.SendInfoPresenter$Companion",
                "com.heytap.health.watch.music.control.z"));
        anchors.put(SLEEP_DELETE, knownClass(SLEEP_DELETE, index,
                "com.heytap.databaseengineservice.store.j",
                "com.heytap.databaseengineservice.store.SportDataStore"));
        anchors.put(SLEEP_STAT_REPLACE, knownClass(SLEEP_STAT_REPLACE, index,
                "com.heytap.databaseengineservice.store.stat.SleepStatProcess"));
        anchors.put(STEP_AGGREGATE, knownClass(STEP_AGGREGATE, index,
                "com.heytap.databaseengineservice.store.stat.SportDataStatProcess",
                "com.heytap.databaseengineservice.store.l"));
        anchors.put(HEALTH_IMPORT, knownClass(HEALTH_IMPORT, index, SPORT_API));
        anchors.put(LOCK_CARD, knownClass(LOCK_CARD, index,
                "com.heytap.health.core.provider.adapter.open.SportDataAdapter",
                "com.heytap.health.core.provider.adapter.open.y"));
        anchors.put(SLEEP_HOME, knownClass(SLEEP_HOME, index,
                "com.heytap.health.main.card.SleepCard"));
        anchors.put(HOME_METRIC, knownClass(HOME_METRIC, index,
                "com.heytap.health.main.card.common.HealthBaseCard", "mz.c",
                "com.heytap.health.main.viewmodel.StepCardViewModel"));
        anchors.put(NOTIFICATION_ACCESS, knownClass(NOTIFICATION_ACCESS, index,
                "com.heytap.health.watch.notification.NotificationListenerUtil",
                "com.heytap.health.watch.notification.w0",
                "com.heytap.health.watch.notification.HealthNotificationRegisterCenter",
                "com.heytap.health.watch.notification.d0"));
        anchors.put(DND, resolved(DND, "fallback", "", "", "module-broadcast"));
        anchors.put(LOGIN_DEBUG, resolved(LOGIN_DEBUG, "fallback", "", "",
                "framework-activity-process-hooks"));
        return anchors;
    }

    private static Anchor accountRestore(HostDexIndex index) {
        String wallet = "()Lcom/heytap/health/account/internal/IInternal;";
        String getAccount = "()Lcom/heytap/health/account/impl/manager/o;";
        String getSsoid = "()Ljava/lang/String;";
        boolean walletOk = index.hasMethod(WALLET, "b", wallet);
        boolean internalOk = index.hasMethod(INTERNAL, "getAccount", getAccount);
        boolean ssoidOk = index.hasMethod(ACCOUNT, "getSsoid", getSsoid);
        if (walletOk && internalOk && ssoidOk) {
            return resolved(ACCOUNT_RESTORE, "signature", WALLET, "b()", "wallet-internal-account");
        }
        if (index.hasMethod(TOURIST, "getIsInTouristMode", "()Z")
                && index.hasMethod(TOURIST, "setIsInTouristMode", "(Z)V")) {
            return resolved(ACCOUNT_RESTORE, "signature", TOURIST,
                    "getIsInTouristMode()/setIsInTouristMode(Z)", "legacy-tourist");
        }
        return missing(ACCOUNT_RESTORE, "account-restore-classes wallet=" + walletOk
                + ",internal=" + internalOk + ",ssoid=" + ssoidOk);
    }

    private static Anchor heytapContext(HostDexIndex index) {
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

    private static Anchor insertSport(HostDexIndex index) {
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

    private static Anchor sleepSegment(HostDexIndex index) {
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

    private static Anchor panelInit(HostDexIndex index) {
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
        return missing(PANEL_INIT, "panel-init-method");
    }

    private static Anchor panelFunction(HostDexIndex index) {
        HostDexIndex.HostClass panel = index.hostClass(PANEL_ACTIVITY);
        if (panel == null) return missing(PANEL_FUNCTION, "panel-activity");
        if (has(panel, "showNewFunctionItem", "()Z") || has(panel, "showNewFunctionItem", "()V")) {
            return resolved(PANEL_FUNCTION, "literal", PANEL_ACTIVITY, "showNewFunctionItem",
                    "legacy-panel-function");
        }
        List<String> candidates = new ArrayList<>();
        for (HostDexIndex.MethodSig method : panel.methods) {
            if ("()Z".equals(method.descriptor())) candidates.add(method.name());
        }
        if (candidates.size() == 1) {
            return resolved(PANEL_FUNCTION, "signature", PANEL_ACTIVITY,
                    candidates.get(0) + "()", "single-boolean-query");
        }
        if (candidates.size() > 1) {
            return new Anchor(PANEL_FUNCTION, State.AMBIGUOUS, "signature", PANEL_ACTIVITY,
                    null, "boolean-queries=" + String.join(",", candidates), candidates.size());
        }
        return missing(PANEL_FUNCTION, "panel-function-method");
    }

    private static Anchor deviceImageWatch(HostDexIndex index) {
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

    private static Anchor watchFace(HostDexIndex index) {
        HostDexIndex.HostClass item = index.hostClass(WATCH_FACE_ITEM);
        if (item != null && has(item, "initData", "(Ljava/util/Map;)V")) {
            return resolved(WATCH_FACE, "literal", WATCH_FACE_ITEM, "initData(Map)",
                    "legacy-watch-face-item");
        }
        List<String> candidates = new ArrayList<>();
        for (String name : index.wearableClasses()) {
            HostDexIndex.HostClass row = index.hostClass(name);
            if (row == null) continue;
            for (HostDexIndex.MethodSig method : row.methods) {
                if ("interceptEvent".equals(method.name())
                        && method.descriptor().startsWith("(L")
                        && method.descriptor().endsWith(";)Z")) {
                    candidates.add(name);
                    break;
                }
            }
        }
        if (candidates.size() == 1) {
            return resolved(WATCH_FACE, "signature", candidates.get(0), "interceptEvent(Event)",
                    "wearable-row");
        }
        if (candidates.size() > 1) {
            return new Anchor(WATCH_FACE, State.AMBIGUOUS, "signature", null, "interceptEvent",
                    "wearable-rows=" + candidates.size(), candidates.size());
        }
        return missing(WATCH_FACE, "watch-face-row");
    }

    private static Anchor knownClass(String role, HostDexIndex index, String... classes) {
        for (String name : classes) {
            if (!name.isBlank() && index.hasClass(name)) {
                return resolved(role, "exact", name, "", "class-present");
            }
        }
        return missing(role, "classes=" + String.join(",", classes));
    }

    private static Anchor wearableRow(HostDexIndex index) {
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
                "wearable-classes=" + rows.size(), rows.size());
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
