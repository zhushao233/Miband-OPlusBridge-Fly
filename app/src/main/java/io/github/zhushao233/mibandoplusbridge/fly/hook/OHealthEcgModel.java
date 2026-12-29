// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import io.github.zhushao233.mibandoplusbridge.fly.data.EcgPayload;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/** Reflection boundary for the OPPO Health ECG record model (table 1012). */
final class OHealthEcgModel {
    static final int TABLE = 1012;

    private final Class<?> modelClass;
    private final Constructor<?> constructor;
    private final Method setAccount, setDevice, setStart, setEnd, setAvg, setData,
            setResultId, setResultName, setEcgId;
    private final Method setHand, setSource, setDeviceVersion, setVersion, setMaxHeartRate;
    private final Method getStart, getEnd, getEcgId;

    OHealthEcgModel(ClassLoader loader) throws ReflectiveOperationException {
        modelClass = Class.forName("com.heytap.databaseengine.model.ECGRecord", false, loader);
        constructor = modelClass.getConstructor();
        setAccount = modelClass.getMethod("setSsoid", String.class);
        setDevice = modelClass.getMethod("setDeviceUniqueId", String.class);
        setStart = modelClass.getMethod("setStartTimestamp", long.class);
        setEnd = modelClass.getMethod("setEndTimestamp", long.class);
        setAvg = modelClass.getMethod("setAvgHeartRate", int.class);
        setData = modelClass.getMethod("setData", String.class);
        setResultId = modelClass.getMethod("setEcgResultId", String.class);
        setResultName = modelClass.getMethod("setEcgResultName", String.class);
        setEcgId = modelClass.getMethod("setEcgId", String.class);
        setHand = optional("setHand", int.class);
        setSource = optional("setSource", Integer.class);
        setDeviceVersion = optional("setDeviceVersion", int.class);
        setVersion = optional("setVersion", int.class);
        setMaxHeartRate = optional("setMaxHeartRate", int.class);
        getStart = modelClass.getMethod("getStartTimestamp");
        getEnd = modelClass.getMethod("getEndTimestamp");
        getEcgId = modelClass.getMethod("getEcgId");
    }

    private Method optional(String name, Class<?> type) {
        try {
            return modelClass.getMethod(name, type);
        } catch (NoSuchMethodException missing) {
            return null;
        }
    }

    Object create(String account, EcgPayload payload, String oppoDeviceId)
            throws ReflectiveOperationException {
        Object record = constructor.newInstance();
        setAccount.invoke(record, account);
        setDevice.invoke(record, oppoDeviceId);
        setStart.invoke(record, payload.startMs);
        setEnd.invoke(record, payload.endMs);
        setAvg.invoke(record, payload.avgHeartRate);
        setData.invoke(record, payload.data);
        setResultId.invoke(record, payload.resultId);
        setResultName.invoke(record, payload.resultName);
        setEcgId.invoke(record, payload.recordId);
        if (setHand != null) setHand.invoke(record, 0);
        if (setSource != null) setSource.invoke(record, Integer.valueOf(0));
        if (setDeviceVersion != null) setDeviceVersion.invoke(record, 0);
        if (setVersion != null) setVersion.invoke(record, 0);
        if (setMaxHeartRate != null) setMaxHeartRate.invoke(record, payload.avgHeartRate);
        return record;
    }

    boolean contains(List<?> rows, EcgPayload payload) {
        if (rows == null) return false;
        for (Object row : rows) {
            if (!modelClass.isInstance(row)) continue;
            try {
                Object start = getStart.invoke(row);
                Object end = getEnd.invoke(row);
                Object ecgId = getEcgId.invoke(row);
                if (payload.recordId.equals(ecgId)) return true;
                if (start instanceof Long && end instanceof Long
                        && (Long) start == payload.startMs && (Long) end == payload.endMs) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return false;
    }
}
