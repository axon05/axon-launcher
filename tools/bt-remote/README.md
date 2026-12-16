# Bluetooth test remote

Turns an Android phone into a Bluetooth remote for the TV, controlled over adb. Key presses reach the TV over its
real Bluetooth adapter and HID host, like the Google TV remote's, so tests see the same input path, timing and
device classes (`KEYBOARD | DPAD | BATTERY | EXTERNAL`) as with the remote. `adb shell input keyevent` skips all
of that.

Two parts:

- `app/`: the phone app. It registers a Bluetooth HID device (subclass remote control) whose report is a TV
  remote's consumer-control buttons: OK (menu pick), the arrows (menu up, down, left, right), back, home,
  play/pause, volume, mute and menu. There are no keyboard keys, so the TV sees no letters.
- `shell/BtTool.java`: runs on the TV through `app_process` as the adb shell, which holds `BLUETOOTH_PRIVILEGED`.
  It lets the TV open the HID connection (`connect`) or forget the phone (`unpair`).

Tested with a Pixel 6 (Android 17) and the Google TV Streamer (Android 14).

## Build

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
cd shell
javac --release 11 -cp $ANDROID_HOME/platforms/android-36/android.jar -d . BtTool.java
$ANDROID_HOME/build-tools/36.1.0/d8 --output . BtTool.class && mv classes.dex bttool.dex
```

## Set up once

`PHONE` and `TV` are the adb serials, `TV_ADDR` and `PHONE_ADDR` the Bluetooth addresses
(`adb shell settings get secure bluetooth_address` on the TV; on the phone, Settings > About phone).

```sh
adb -s $PHONE install -r app-debug.apk
adb -s $PHONE shell pm grant app.axon.btremote android.permission.BLUETOOTH_CONNECT
adb -s $PHONE shell am start-foreground-service -n app.axon.btremote/.RemoteService --es cmd status
adb -s $TV push shell/bttool.dex /data/local/tmp/

# Pair from the phone, then confirm on both screens (the TV shows "Bluetooth pairing request").
adb -s $PHONE shell am start-foreground-service -n app.axon.btremote/.RemoteService --es cmd pair --es addr $TV_ADDR

# The TV opens the HID connection itself; it refuses the phone's first attempt from an unknown input device.
adb -s $TV shell CLASSPATH=/data/local/tmp/bttool.dex app_process / BtTool connect $PHONE_ADDR
```

The TV then lists an input device named after the phone (`adb shell dumpsys input`).

Pairing from the TV's own accessory search doesn't work: Android 17 no longer lets anything change the phone's
class of device, and the TV only lists devices whose class is a peripheral. Google IDs or names don't help either:
the TV's remote service drops unknown devices that claim to be a Google remote.

## Press keys

```sh
adb -s $PHONE shell am start-foreground-service -n app.axon.btremote/.RemoteService \
    --es cmd keys --es keys DUDURRLL --ei gap 450
```

| Key | Button | Key | Button |
|---|---|---|---|
| `U` `D` `L` `R` | Arrows | `P` | Play/pause |
| `C` | OK | `+` `-` | Volume |
| `H` | OK held 800 ms | `X` | Mute |
| `B` | Back | `N` | Menu |
| `M` | Home | | |

`gap` is the pause between presses in ms (default 450); each press is held 100 ms. The app logs every press with
its uptime under the tag `BtRemote` and ends a sequence with `sent <keys>`, so a script can wait for it.

## Other commands

| `--es cmd` | Does |
|---|---|
| `status` | Logs the adapter, registration, connected TV and bonded devices |
| `connect --es addr <TV>` | Reconnects from the phone (works once the TV has connected before) |
| `disconnect` | Drops the connection |
| `unpair --es addr <TV>` | Forgets the TV on the phone |
| `stop` | Unregisters the remote and stops the service |

To start over: `BtTool unpair <PHONE_ADDR>` on the TV and `--es cmd unpair` on the phone, then set up again.
The TV keeps a device's HID descriptor until it's unpaired, so a changed descriptor needs a new pairing.
