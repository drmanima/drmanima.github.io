package de.drmanima.jarvisclock;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.util.Log;

/** The phone's flashlight. It also notices when something else switches the light. */
final class Torch extends CameraManager.TorchCallback {

    private final CameraManager cameras;
    private String cameraId;
    private boolean on;
    private boolean switchedOnHere;

    Torch(Context context) {
        cameras = context.getSystemService(CameraManager.class);
    }

    void start(Handler handler) {
        cameraId = findFlash();
        if (cameraId != null) cameras.registerTorchCallback(this, handler);
    }

    void stop() {
        if (cameraId == null) return;
        if (on && switchedOnHere) set(false);
        cameras.unregisterTorchCallback(this);
    }

    boolean isAvailable() {
        return cameraId != null;
    }

    boolean isOn() {
        return on;
    }

    /** Returns false if the light cannot be switched now, for example while the camera is in use. */
    boolean toggle() {
        return set(!on);
    }

    @Override
    public void onTorchModeChanged(String id, boolean enabled) {
        if (id.equals(cameraId)) on = enabled;
    }

    private boolean set(boolean enabled) {
        try {
            cameras.setTorchMode(cameraId, enabled);
            switchedOnHere = enabled;
            return true;
        } catch (CameraAccessException | RuntimeException e) {
            Log.w("JarvisClock", "Cannot switch the light", e);
            return false;
        }
    }

    private String findFlash() {
        try {
            for (String id : cameras.getCameraIdList()) {
                Boolean flash = cameras.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) return id;
            }
        } catch (CameraAccessException | RuntimeException e) {
            Log.w("JarvisClock", "Cannot look for a flash", e);
        }
        return null;
    }
}
