import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import java.lang.reflect.Method;

/**
 * Bluetooth system calls on the TV, run as the adb shell (which holds BLUETOOTH_PRIVILEGED):
 *   adb push bttool.dex /data/local/tmp/
 *   adb shell CLASSPATH=/data/local/tmp/bttool.dex app_process / BtTool connect AA:BB:CC:DD:EE:FF
 * connect: the TV connects every profile the device allows, the HID host included (BluetoothDevice.connect), so it
 *          knows the phone as an input device; the phone alone can't open the HID channel the first time.
 * unpair:  the TV forgets the device (BluetoothDevice.removeBond).
 */
public class BtTool {
    public static void main(String[] args) throws Exception {
        // System APIs are hidden from app_process too; exempt everything (as scrcpy does).
        Class<?> vm = Class.forName("dalvik.system.VMRuntime");
        Object runtime = vm.getDeclaredMethod("getRuntime").invoke(null);
        vm.getDeclaredMethod("setHiddenApiExemptions", String[].class).invoke(runtime, (Object) new String[]{"L"});
        // app_process skips the app start-up that registers the Bluetooth service manager.
        android.os.Looper.prepareMainLooper();
        Class.forName("android.app.ActivityThread").getMethod("initializeMainlineModules").invoke(null);
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        BluetoothDevice device = adapter.getRemoteDevice(args[1].toUpperCase());
        switch (args[0]) {
            case "connect":
                System.out.println("connect " + device.getAddress() + ": " + BluetoothDevice.class.getMethod("connect").invoke(device) + " (0 = success)");
                break;
            case "unpair":
                System.out.println("removeBond " + device.getAddress() + ": " + BluetoothDevice.class.getMethod("removeBond").invoke(device));
                break;
            default:
                System.out.println("usage: BtTool connect|unpair <address>");
        }
    }
}
