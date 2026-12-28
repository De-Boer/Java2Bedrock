# java2bedrock
A tool to join Bedrock worlds and Realms by being on Java edition
# Java2Bedrock

Join Minecraft **Bedrock** Realms, friends' worlds and servers from Minecraft **Java** Edition.

Java2Bedrock is a small app around [ViaProxy](https://github.com/ViaVersion/ViaProxy). The app signs you in,
finds the Realm or world, and starts a proxy on your own computer that translates between Java and Bedrock.

## Features

- **Realms:** add a Realm with its invite code and join it.
- **Friends' worlds:** see which worlds your Xbox friends have open and join them.
- **Address:** join a Bedrock server or LAN world by IP address (not tested much).

## Using it

You need Minecraft Java Edition and a Microsoft account that owns Minecraft Bedrock Edition.

1. Download the file for your system from **Releases** and start it (see below). It brings its own Java.
2. Click **Sign in with Microsoft** and enter the code shown in your browser.
3. Pick a Realm or a world and click **Join**.
4. Wait for **Ready**, then connect in Minecraft Java to `127.0.0.1:25570`.

For a friend's world, your friend has to be in the world with multiplayer on, and you have to be friends on Xbox.

| System | File | How to start |
| --- | --- | --- |
| Windows | `Java2Bedrock.exe` | Double-click. Windows may warn because it is not digitally signed. |
| Linux (x86_64) | `Java2Bedrock-Linux-x86_64.run` | `chmod +x Java2Bedrock-Linux-x86_64.run`, then `./Java2Bedrock-Linux-x86_64.run` |
| macOS, Intel and Apple Silicon | `Java2Bedrock-macOS-universal.dmg` | See below |

On macOS, open the `.dmg` and drag **Java2Bedrock** onto **Applications**. The app is not signed by Apple, so macOS blocks it the
first time: open **System Settings > Privacy & Security** and click **Open Anyway**, or run this in Terminal:

```bash
xattr -dr com.apple.quarantine /Applications/Java2Bedrock.app
```

The Linux version is tested on Ubuntu (starting, not yet joining). The macOS versions have not been run on a Mac yet.

## Build from source

You need a Java JDK 21 or newer. The first build downloads what it needs (ViaProxy, and a Java runtime for macOS) and
checks every download against its hash. Run the command in the folder that contains `src`. Click your system:

<details>
<summary><b>Windows</b></summary>

PowerShell:

```powershell
.\src\build.bat
```

Command Prompt (cmd):

```bat
src\build.bat
```

Result: `releases\Java2Bedrock.exe`

</details>

<details>
<summary><b>Linux</b></summary>

```bash
bash src/build.sh
```

Result: `releases/Java2Bedrock-Linux-x86_64.run`

</details>

<details>
<summary><b>macOS</b></summary>

```bash
bash src/build.sh universal
```

Result: `releases/Java2Bedrock-macOS-universal.dmg`, which runs on Intel and Apple Silicon Macs. For a smaller file
for one processor, use `intel` or `silicon` instead of `universal`.

</details>

## Troubleshooting

| Message | What to do |
| --- | --- |
| `Connect failed` or `Connection timed out` | Click **Stop**, then **Join** again. |
| `No worlds found` | Check that your friend is in the world right now and that you are Xbox friends. |
| `NotAllowed` or `NonceMissing` | Click **Stop**, then **Join** again. |
| `Port 25570 is already in use` | Close the other Java2Bedrock window. |

## Your data

Your sign-in is stored in `saves.json` in:

- Windows: `%LOCALAPPDATA%\Java2Bedrock`
- macOS: `~/Library/Application Support/Java2Bedrock`
- Linux: `~/.local/share/Java2Bedrock`

**Never share that file or commit it:** whoever has it can use your account. To sign out, close the app and delete
that folder. The proxy only listens on `127.0.0.1`, so other computers cannot connect through it.

## How joining a friend's world works

Bedrock only lets you into a friend's world after you joined its Xbox multiplayer session and the host handed you a
one-time code. `XboxSession.java` does that, and `NoncePlugin.java` (a ViaProxy plugin) sends the code along when
logging in. This is not officially documented and can stop working after a Minecraft update.

## Credits

- [ViaProxy](https://github.com/ViaVersion/ViaProxy), ViaBedrock and MinecraftAuth do the heavy lifting.
- [MCXboxBroadcast](https://github.com/MCXboxBroadcast/Broadcaster),
  [go-xsapi](https://github.com/df-mc/go-xsapi) and [gophertunnel](https://github.com/Sandertv/gophertunnel)
  showed how Bedrock's multiplayer sessions work.

## Disclaimer

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft. Bedrock support in
ViaProxy is experimental, so expect glitches. Use at your own risk.

## License

[GPL-3.0](LICENSE), the same as ViaProxy. The released apps also contain a Java runtime, whose license files are in
its `legal` folder.
