// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.List;

/** Read-only host dex queries shared by the DexKit and legacy scanners. */
interface HostDexLookup {
    boolean hasClass(String name);

    boolean hasMethod(String owner, String name, String descriptor);

    boolean hasField(String owner, String name, String type);

    boolean hasLiteral(String literal);

    HostDexIndex.HostClass hostClass(String name);

    List<String> wearableClasses();

    int dexCount();

    int classCount();

    int methodCount();

    int literalCount();
}
