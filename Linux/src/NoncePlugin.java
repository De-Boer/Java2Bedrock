import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import java.util.HashMap;
import java.util.Map;
import net.lenni0451.lambdaevents.EventHandler;
import net.raphimc.viabedrock.protocol.provider.SkinProvider;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.plugins.ViaProxyPlugin;
import net.raphimc.viaproxy.plugins.events.ProxyStartEvent;

/**
 * Runs inside the engine: adds the host's code to the data the engine sends when it logs in to a Bedrock world.
 * The engine has no option for this, but it lets a plugin replace the part that builds that data.
 */
public class NoncePlugin extends ViaProxyPlugin {
    @Override
    public void onEnable() {
        if (!System.getProperty("java2bedrock.nonce", "").isEmpty()) ViaProxy.EVENT_MANAGER.register(this);
    }

    @EventHandler
    public void onStart(ProxyStartEvent event) {
        String nonce = System.getProperty("java2bedrock.nonce");
        Via.getManager().getProviders().use(SkinProvider.class, new SkinProvider() {
            @Override
            public Map<String, Object> getClientPlayerSkin(UserConnection user) {
                Map<String, Object> data = new HashMap<>(super.getClientPlayerSkin(user));
                data.put("Nonce", nonce);
                return data;
            }
        });
        System.out.println("Java2Bedrock: added the host's code to the login");
    }
}
