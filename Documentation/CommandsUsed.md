- cd /d "%LOCALAPPDATA%\Android\Sdk\platform-tools"
- adb devices

List of devices attached
emulator-5554    device

- adb -e shell mkdir -p /sdcard/Download/TempSamples

- adb -e push "D:\RepoAndroid\KomiUnKu\app\src\main\java\com\gabriel\komiunku\TempSamples\CBZs\." /sdcard/Download/TempSamples/

- adb -e shell ls /sdcard/Download/TempSamples/