import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JCheckBox;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import net.raphimc.minecraftauth.MinecraftAuth;
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager;
import net.raphimc.minecraftauth.extra.realms.model.RealmsJoinInformation;
import net.raphimc.minecraftauth.extra.realms.model.RealmsServer;
import net.raphimc.minecraftauth.extra.realms.service.impl.BedrockRealmsService;
import net.raphimc.minecraftauth.msa.model.MsaDeviceCode;
import net.raphimc.minecraftauth.msa.service.impl.DeviceCodeMsaAuthService;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;

public class Java2Bedrock {
    private static final int PORT = 25570;
    private static final String ADDRESS = "127.0.0.1:" + PORT;
    private static final String ACCOUNT_TYPE = "net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount";

    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    private final Path data = dataDirectory();
    private final Path saves = data.resolve("saves.json");
    private final Path engine;

    private final JFrame frame = new JFrame("Java2Bedrock");
    private final JLabel accountLabel = new JLabel("Not signed in");
    private final JButton loginButton = new JButton("Sign in with Microsoft");
    private final JTextField codeField = new JTextField();
    private final JButton codeButton = new JButton("Add code");
    private final DefaultListModel<RealmsServer> realms = new DefaultListModel<>();
    private final JList<RealmsServer> realmList = new JList<>(realms);
    private final JButton joinButton = new JButton("Join");
    private final JButton stopButton = new JButton("Stop");
    private final JButton refreshButton = new JButton("Refresh");
    private final DefaultListModel<World> worlds = new DefaultListModel<>();
    private final JList<World> worldList = new JList<>(worlds);
    private final JButton worldJoinButton = new JButton("Join");
    private final JButton worldRefreshButton = new JButton("Refresh");
    private final JTextField addressField = new JTextField();
    private final JCheckBox lanBox = new JCheckBox("World on my own network (LAN)");
    private final JButton addressButton = new JButton("Join address");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTextArea log = new JTextArea(8, 60);

    private Process proxy;
    private volatile XboxSession xboxSession;
    private final Path self;
    private boolean busy;

    public static void main(String[] args) throws Exception {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(() -> new Java2Bedrock().open());
    }

    // Each system has its own place for a program's data.
    private static Path dataDirectory() {
        if (WINDOWS) return Path.of(System.getenv("LOCALAPPDATA"), "Java2Bedrock");
        String home = System.getProperty("user.home");
        if (System.getProperty("os.name").startsWith("Mac")) {
            return Path.of(home, "Library", "Application Support", "Java2Bedrock");
        }
        String xdg = System.getenv("XDG_DATA_HOME");
        Path base = xdg != null && !xdg.isBlank() ? Path.of(xdg) : Path.of(home, ".local", "share");
        return base.resolve("Java2Bedrock");
    }

    Java2Bedrock() {
        try {
            self = Path.of(Java2Bedrock.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        engine = self.resolveSibling("ViaProxy.jar");
        build();
        Runtime.getRuntime().addShutdownHook(new Thread(this::stopProxy));
    }

    private void build() {
        JPanel account = new JPanel(new BorderLayout(8, 0));
        account.add(accountLabel, BorderLayout.CENTER);
        account.add(loginButton, BorderLayout.EAST);

        JPanel code = new JPanel(new BorderLayout(8, 0));
        code.add(new JLabel("Realm code:"), BorderLayout.WEST);
        code.add(codeField, BorderLayout.CENTER);
        code.add(codeButton, BorderLayout.EAST);

        realmList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        realmList.setCellRenderer((list, realm, index, selected, focus) ->
                row(list, realm.getNameOr("(unnamed)") + (realm.isExpired() ? "  (expired)" : ""), selected));
        worldList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        worldList.setCellRenderer((list, world, index, selected, focus) -> row(list, world.label(), selected));

        JPanel realmButtons = new JPanel(new GridLayout(1, 2, 8, 0));
        realmButtons.add(refreshButton);
        realmButtons.add(joinButton);

        JPanel realmTab = new JPanel(new BorderLayout(0, 8));
        realmTab.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        realmTab.add(code, BorderLayout.NORTH);
        realmTab.add(new JScrollPane(realmList), BorderLayout.CENTER);
        realmTab.add(realmButtons, BorderLayout.SOUTH);

        JPanel worldButtons = new JPanel(new GridLayout(1, 2, 8, 0));
        worldButtons.add(worldRefreshButton);
        worldButtons.add(worldJoinButton);

        JPanel address = new JPanel(new BorderLayout(8, 0));
        address.add(new JLabel("Or address:"), BorderLayout.WEST);
        address.add(addressField, BorderLayout.CENTER);
        address.add(addressButton, BorderLayout.EAST);
        addressField.setToolTipText("IP address of a Bedrock server or LAN world, optionally with :port");

        JPanel worldActions = new JPanel(new GridLayout(3, 1, 0, 8));
        worldActions.add(worldButtons);
        worldActions.add(address);
        worldActions.add(lanBox);

        JPanel worldTab = new JPanel(new BorderLayout(0, 8));
        worldTab.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        worldTab.add(new JLabel("Worlds of your Xbox friends:"), BorderLayout.NORTH);
        worldTab.add(new JScrollPane(worldList), BorderLayout.CENTER);
        worldTab.add(worldActions, BorderLayout.SOUTH);

        tabs.addTab("Realms", realmTab);
        tabs.addTab("Worlds", worldTab);

        JButton copyButton = new JButton("Copy server address (" + ADDRESS + ")");
        copyButton.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(ADDRESS), null));

        JPanel shared = new JPanel(new BorderLayout(8, 0));
        shared.add(stopButton, BorderLayout.WEST);
        shared.add(copyButton, BorderLayout.CENTER);

        log.setEditable(false);
        log.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));

        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.add(shared, BorderLayout.NORTH);
        bottom.add(new JScrollPane(log), BorderLayout.CENTER);

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        root.add(account, BorderLayout.NORTH);
        root.add(tabs, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);

        loginButton.addActionListener(e -> login());
        codeButton.addActionListener(e -> addCode());
        codeField.addActionListener(e -> addCode());
        refreshButton.addActionListener(e -> refresh());
        joinButton.addActionListener(e -> join());
        stopButton.addActionListener(e -> {
            stopProxy();
            say("Stopped.");
            update();
        });
        realmList.addListSelectionListener(e -> update());
        worldRefreshButton.addActionListener(e -> refreshWorlds());
        worldJoinButton.addActionListener(e -> joinWorld());
        addressButton.addActionListener(e -> joinAddress());
        addressField.addActionListener(e -> joinAddress());
        worldList.addListSelectionListener(e -> update());
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedIndex() == 1 && worlds.isEmpty() && worldRefreshButton.isEnabled()) refreshWorlds();
        });

        frame.setContentPane(root);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.pack();
        frame.setMinimumSize(frame.getSize());
        frame.setLocationRelativeTo(null);
        update();
    }

    private static JLabel row(JList<?> list, String text, boolean selected) {
        JLabel label = new JLabel();
        label.putClientProperty("html.disable", true); // names come from other players
        label.setText(text);
        label.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        label.setOpaque(true);
        label.setBackground(selected ? list.getSelectionBackground() : list.getBackground());
        label.setForeground(selected ? list.getSelectionForeground() : list.getForeground());
        return label;
    }

    private void open() {
        frame.setVisible(true);
        if (Files.exists(saves)) refresh();
        else say("Click 'Sign in with Microsoft' to get started.");
    }

    private void update() {
        boolean loggedIn = Files.exists(saves);
        boolean running = proxy != null && proxy.isAlive();
        loginButton.setEnabled(!busy && !running);
        codeButton.setEnabled(!busy && !running && loggedIn);
        refreshButton.setEnabled(!busy && !running && loggedIn);
        joinButton.setEnabled(!busy && !running && realmList.getSelectedValue() != null);
        stopButton.setEnabled(running);
        worldRefreshButton.setEnabled(!busy && !running && loggedIn);
        worldJoinButton.setEnabled(!busy && !running && worldList.getSelectedValue() != null);
        addressButton.setEnabled(!busy && !running && loggedIn);
    }

    private void say(String text) {
        SwingUtilities.invokeLater(() -> {
            log.append(text + "\n");
            log.setCaretPosition(log.getDocument().getLength());
        });
    }

    private <T> void background(String what, Callable<T> work, Consumer<T> done) {
        busy = true;
        update();
        say(what);
        Thread thread = new Thread(() -> {
            try {
                T result = work.call();
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    done.accept(result);
                    update();
                });
            } catch (Throwable t) {
                say("Failed: " + (t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName()));
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    update();
                });
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    private void store(BedrockAuthManager manager) {
        try {
            JsonObject account = BedrockAuthManager.toJson(manager);
            account.addProperty("accountType", ACCOUNT_TYPE);
            JsonArray accounts = new JsonArray();
            accounts.add(account);
            JsonObject root = new JsonObject();
            root.add("accountsV4", accounts);
            root.add("ui", new JsonObject());
            Files.createDirectories(data);
            // The sign-in is as good as a password: on Linux and macOS, keep other users out.
            if (!WINDOWS) Files.setPosixFilePermissions(data, PosixFilePermissions.fromString("rwx------"));
            Files.writeString(saves, root.toString());
        } catch (IOException e) {
            say("Could not save the sign-in: " + e.getMessage());
        }
    }

    // Reloaded on every use, because the engine refreshes the tokens in this file while it runs.
    private BedrockAuthManager account() throws IOException {
        JsonObject json = JsonParser.parseString(Files.readString(saves)).getAsJsonObject()
                .getAsJsonArray("accountsV4").get(0).getAsJsonObject();
        BedrockAuthManager manager = BedrockAuthManager.fromJson(MinecraftAuth.createHttpClient(),
                ProtocolConstants.BEDROCK_VERSION_NAME, json);
        manager.getChangeListeners().add(() -> store(manager));
        return manager;
    }

    private BedrockRealmsService service(BedrockAuthManager manager) {
        return new BedrockRealmsService(MinecraftAuth.createHttpClient(),
                ProtocolConstants.BEDROCK_VERSION_NAME, manager.getRealmsXstsToken());
    }

    private void login() {
        background("Signing in...", () -> {
            Consumer<MsaDeviceCode> showCode = code -> SwingUtilities.invokeLater(() -> {
                say("Open " + code.getVerificationUri() + " and enter: " + code.getUserCode());
                try {
                    Desktop.getDesktop().browse(URI.create(code.getDirectVerificationUri()));
                } catch (Exception e) {
                    say("Open the link above in your browser yourself.");
                }
            });
            BedrockAuthManager manager = BedrockAuthManager
                    .create(MinecraftAuth.createHttpClient(), ProtocolConstants.BEDROCK_VERSION_NAME)
                    .login(DeviceCodeMsaAuthService::new, showCode);
            manager.getMinecraftMultiplayerToken().refreshUnchecked();
            store(manager);
            return manager;
        }, manager -> {
            say("Signed in.");
            refresh();
        });
    }

    private record Overview(String name, List<RealmsServer> worlds) {
    }

    private void refresh() {
        background("Loading Realms...", () -> {
            BedrockAuthManager manager = account();
            var profile = manager.getMinecraftMultiplayerToken();
            if (!profile.hasValue()) profile.refreshUnchecked();
            return new Overview(profile.getCached().getDisplayName(), service(manager).getWorlds());
        }, overview -> {
            accountLabel.setText("Signed in as " + overview.name());
            realms.clear();
            overview.worlds().forEach(realms::addElement);
            if (!realms.isEmpty()) realmList.setSelectedIndex(0);
            say(realms.isEmpty() ? "No Realms yet. Enter your Realm code above." : "Pick a Realm and click Join.");
        });
    }

    private void addCode() {
        String text = codeField.getText().trim().replaceAll("/+$", "");
        String code = text.substring(text.lastIndexOf('/') + 1);
        if (code.isEmpty() || !codeButton.isEnabled()) return;
        background("Checking code...", () -> service(account()).acceptInvite(code).getNameOr("(unnamed)"), name -> {
            codeField.setText("");
            say("Added: " + name);
            refresh();
        });
    }

    private void join() {
        RealmsServer realm = realmList.getSelectedValue();
        if (realm == null || !canStart()) return;
        background("Waking up the Realm...", () -> {
            RealmsJoinInformation info = service(account()).joinWorld(realm);
            String prefix = switch (info.getNetworkProtocol()) {
                case "NETHERNET" -> "nethernet-xbox://";
                case "NETHERNET_JSONRPC" -> "nethernet-xbox-json-rpc://";
                default -> "";
            };
            startProxy(prefix + info.getAddress(), "");
            return true;
        }, started -> say("Starting the engine. Wait for 'Ready'."));
    }

    private boolean canStart() {
        if (portFree()) return true;
        JOptionPane.showMessageDialog(frame, "Port " + PORT + " is already in use. Is Java2Bedrock already running?");
        return false;
    }

    record World(String owner, String host, String name, String version, int players, int max, String backend,
                 String handle, String sessionUrl) {
        String label() {
            return name + "  -  " + host + "  (" + players + "/" + max + ", " + version + ")";
        }
    }

    private static String text(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static int number(JsonObject json, String key) {
        try {
            return Integer.parseInt(text(json, key));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // Returns null when the world offers no way to connect that the engine understands.
    private static String backend(JsonObject properties) {
        JsonElement connections = properties.get("SupportedConnections");
        if (connections == null || !connections.isJsonArray()) return null;
        String netherNet = null;
        String direct = null;
        for (JsonElement element : connections.getAsJsonArray()) {
            JsonObject connection = element.getAsJsonObject();
            String pmsg = text(connection, "PmsgId");
            if (number(connection, "ConnectionType") == 7 && !pmsg.isEmpty()) return "nethernet-xbox-json-rpc://" + pmsg;
            // Kept as text: these ids do not fit in a long.
            String id = text(connection, "NetherNetId");
            if (id.isEmpty()) id = text(connection, "WebRTCNetworkId");
            if (!id.isEmpty() && !id.equals("0")) netherNet = "nethernet-xbox://" + id;
            String ip = text(connection, "HostIpAddress");
            if (!ip.isEmpty() && number(connection, "HostPort") > 0) direct = ip + ":" + number(connection, "HostPort");
        }
        return netherNet != null ? netherNet : direct;
    }

    static List<World> parseWorlds(String body) {
        List<World> found = new ArrayList<>();
        JsonElement results = JsonParser.parseString(body).getAsJsonObject().get("results");
        if (results == null || !results.isJsonArray()) return found;
        for (JsonElement element : results.getAsJsonArray()) {
            JsonObject session = element.getAsJsonObject();
            JsonElement custom = session.get("customProperties");
            if (custom == null || !custom.isJsonObject()) continue;
            JsonObject properties = custom.getAsJsonObject();
            String backend = backend(properties);
            if (backend == null) continue;
            JsonElement ref = session.get("sessionRef");
            if (ref == null || !ref.isJsonObject()) continue;
            String sessionUrl = "https://sessiondirectory.xboxlive.com/serviceconfigs/" + text(ref.getAsJsonObject(), "scid")
                    + "/sessionTemplates/" + text(ref.getAsJsonObject(), "templateName")
                    + "/sessions/" + text(ref.getAsJsonObject(), "name");
            found.add(new World(text(session, "ownerXuid"), text(properties, "hostName"), text(properties, "worldName"),
                    text(properties, "version"), number(properties, "MemberCount"),
                    number(properties, "MaxMemberCount"), backend, text(session, "id"), sessionUrl));
        }
        return found;
    }

    // The same question Bedrock itself asks Xbox Live to fill its friends list with worlds.
    private List<World> fetchWorlds() throws Exception {
        BedrockAuthManager manager = account();
        var profile = manager.getMinecraftMultiplayerToken();
        if (!profile.hasValue()) profile.refreshUnchecked();

        JsonObject people = new JsonObject();
        people.addProperty("moniker", "people");
        people.addProperty("monikerXuid", profile.getCached().getXuid());
        JsonObject owners = new JsonObject();
        owners.add("people", people);
        JsonObject query = new JsonObject();
        query.addProperty("type", "activity");
        query.addProperty("scid", "4fc10100-5f7a-4470-899b-280835760c07"); // Minecraft
        query.add("owners", owners);

        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        "https://sessiondirectory.xboxlive.com/handles/query?include=relatedInfo,customProperties"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", manager.getXboxLiveXstsToken().getUpToDate().getAuthorizationHeader())
                .header("Content-Type", "application/json")
                .header("x-xbl-contract-version", "107")
                .POST(HttpRequest.BodyPublishers.ofString(query.toString()))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("Xbox returned error " + response.statusCode());
        return parseWorlds(response.body());
    }

    private void refreshWorlds() {
        background("Loading your friends' worlds...", this::fetchWorlds, found -> {
            worlds.clear();
            found.forEach(worlds::addElement);
            if (!worlds.isEmpty()) worldList.setSelectedIndex(0);
            say(worlds.isEmpty()
                    ? "No worlds found. Your friend has to be in the world right now, with multiplayer on."
                    : "Pick a world and click Join.");
        });
    }

    private void joinWorld() {
        World world = worldList.getSelectedValue();
        if (world == null || !canStart()) return;
        background("Looking up the world...", () -> {
            // Ask again, because the address changes when the host reopens the world.
            World fresh = fetchWorlds().stream()
                    .filter(w -> w.owner().equals(world.owner()) && w.name().equals(world.name()))
                    .findFirst()
                    .orElseThrow(() -> new IOException("This world is no longer open. Click Refresh."));
            stopProxy(); // leaves an earlier visit behind if the engine stopped on its own
            say("Joining the world of " + fresh.host() + "...");
            BedrockAuthManager manager = account();
            var profile = manager.getMinecraftMultiplayerToken();
            if (!profile.hasValue()) profile.refreshUnchecked();
            XboxSession session = XboxSession.join(
                    manager.getXboxLiveXstsToken().getUpToDate().getAuthorizationHeader(),
                    profile.getCached().getXuid(), fresh.handle(), fresh.sessionUrl());
            if (session.nonce().isEmpty()) say("The host did not send a code; trying without one.");
            xboxSession = session;
            try {
                startProxy(fresh.backend(), session.nonce());
            } catch (IOException e) {
                stopProxy();
                throw e;
            }
            return true;
        }, started -> say("Starting the engine. Wait for 'Ready'."));
    }

    private void joinAddress() {
        String text = addressField.getText().trim();
        if (text.isEmpty() || !addressButton.isEnabled() || !canStart()) return;
        if (text.contains("/") || text.contains(" ")) {
            say("Enter only an IP address or server name, optionally with :port.");
            return;
        }
        String backend = lanBox.isSelected() ? "nethernet-lan://" + text : text;
        background("Connecting to " + text + "...", () -> {
            startProxy(backend, "");
            return true;
        }, started -> say("Starting the engine. Wait for 'Ready'."));
    }

    private boolean portFree() {
        try (ServerSocket socket = new ServerSocket(PORT, 1, InetAddress.getByName("127.0.0.1"))) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    // The app's own jar doubles as the engine plugin that sends the host's code along.
    private void installPlugin() throws IOException {
        if (!Files.isRegularFile(self)) return;
        Path plugins = Files.createDirectories(data.resolve("plugins"));
        Files.copy(self, plugins.resolve("Java2Bedrock.jar"), StandardCopyOption.REPLACE_EXISTING);
    }

    private void startProxy(String backend, String nonce) throws IOException {
        installPlugin();
        String java = Path.of(System.getProperty("java.home"), "bin", WINDOWS ? "java.exe" : "java").toString();
        // Bound to localhost only: whoever reaches this port plays on your account.
        ProcessBuilder builder = new ProcessBuilder(java, "-Djava2bedrock.nonce=" + nonce, "-jar", engine.toString(), "cli",
                "--bind-address", ADDRESS,
                "--backend-address", backend,
                "--backend-version", "Bedrock " + ProtocolConstants.BEDROCK_VERSION_NAME,
                "--auth-method", "ACCOUNT",
                "--minecraft-account-index", "0");
        builder.directory(data.toFile());
        builder.redirectErrorStream(true);
        Process process = builder.start();
        proxy = process;

        Thread reader = new Thread(() -> {
            try (BufferedReader out = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = out.readLine()) != null; ) {
                    String clean = line.replaceAll("\u001B\\[[;\\d]*m", "");
                    if (clean.contains("Binding proxy server")) {
                        say("Ready. In Minecraft Java, connect to " + ADDRESS);
                    } else if (clean.contains("[CONNECT]")) {
                        say("Minecraft is connecting...");
                    } else if (clean.contains("Connect failed") || clean.contains("Connection timed out")) {
                        say(clean + "\nClick Stop, then Join again.");
                    } else if (clean.contains("ERROR") || clean.contains("DISCONNECT]")) {
                        say(clean);
                    }
                }
            } catch (IOException ignored) {
            }
            SwingUtilities.invokeLater(this::update);
        });
        reader.setDaemon(true);
        reader.start();
    }

    private void stopProxy() {
        XboxSession session = xboxSession;
        xboxSession = null;
        if (session != null) session.leave();
        Process process = proxy;
        if (process == null) return;
        process.destroy();
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
