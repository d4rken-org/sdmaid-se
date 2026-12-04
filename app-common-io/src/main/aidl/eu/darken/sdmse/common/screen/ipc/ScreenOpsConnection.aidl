package eu.darken.sdmse.common.screen.ipc;

import eu.darken.sdmse.common.screen.ipc.NodeFingerprint;
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult;

interface ScreenOpsConnection {

    ScreenSnapshotResult snapshotActiveWindow(String expectedPackage);

    int performAction(in int[] path, int action, in NodeFingerprint expect);
}
