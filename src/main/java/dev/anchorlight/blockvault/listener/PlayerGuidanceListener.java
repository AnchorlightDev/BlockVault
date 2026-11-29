package dev.anchorlight.blockvault.listener;

import dev.anchorlight.blockvault.BlockVault;
import dev.anchorlight.blockvault.db.Database;
import dev.anchorlight.blockvault.util.VaultUtil;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Nudges players toward blocks the vault still needs: an actionbar hint while
 * holding one, and a progress line on join. Highest-value feature for actually
 * finishing the collection.
 */
public final class PlayerGuidanceListener implements Listener {
    private final BlockVault plugin;
    private final VaultUtil vaultUtil;

    public PlayerGuidanceListener(BlockVault plugin) {
        this.plugin = plugin;
        this.vaultUtil = new VaultUtil(plugin);
    }

    /** Called from onEnable: refresh the held-block actionbar hint on a short loop. */
    public void start() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!vaultUtil.hasStarted()) return;
            // Only nag inside the vault - the same region /bvsubmit requires, so the
            // hint never fires out on the map or where a block can't be submitted.
            var region = plugin.region();
            if (region == null) return;
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (!region.contains(p.getLocation())) continue;
                ItemStack held = p.getInventory().getItemInMainHand();
                Material type = held.getType();
                if (type == Material.AIR) continue;
                String material = type.getKey().getKey();
                var entry = plugin.manifest().entry(material);
                if (entry == null) continue;
                // Sealed floors don't take donations yet - and naming the block would spoil them.
                if (!plugin.chapters().isOpen(entry.chapter())) continue;
                if (plugin.database().isCollected(material)) continue;
                p.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                        new TextComponent("§eThe vault still needs "
                                + VaultUtil.formatMaterialName(type) + " — §7/bvsubmit"));
            }
        }, 40L, 30L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!vaultUtil.hasStarted()) return;
        int done = plugin.database().collectedCount();
        int total = plugin.manifest().entries().size();
        int pct = total == 0 ? 0 : (int) Math.round(100.0 * done / total);
        plugin.tell(e.getPlayer(), "§7Vault progress: §e" + done + "§7/§e" + total
                + " §7(" + pct + "%). Chapter " + plugin.chapters().current()
                + " is the current floor. §f/bvprogress");

        // If this player lost one or more top spots while away, let them know (once).
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            java.util.List<Database.OvertakeNotice> lost =
                    plugin.database().drainOvertakeNotices(e.getPlayer().getUniqueId());
            if (lost.isEmpty()) return;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (e.getPlayer().isOnline()) sendOvertakeNotice(e.getPlayer(), lost);
            });
        });
    }

    /** Tell a returning player which blocks they've been overtaken on. Main thread. */
    private void sendOvertakeNotice(Player p, java.util.List<Database.OvertakeNotice> lost) {
        if (lost.size() == 1) {
            Database.OvertakeNotice n = lost.get(0);
            plugin.tell(p, "§c⚔ You've been overtaken! §f" + n.byName()
                    + " §7now holds the top spot on §f" + prettyName(n.material())
                    + "§7. Donate more to take it back. §8/bvsubmit");
            return;
        }
        plugin.tell(p, "§c⚔ You've been overtaken on §f" + lost.size()
                + " §cblocks while you were away:");
        int shown = 0;
        for (Database.OvertakeNotice n : lost) {
            if (shown++ >= 8) {
                plugin.tell(p, "§7  …and " + (lost.size() - 8) + " more.");
                break;
            }
            plugin.tell(p, "§7  • §f" + prettyName(n.material()) + " §7— now led by §f" + n.byName());
        }
        plugin.tell(p, "§7Head back to the vault and donate to reclaim them. §8/bvsubmit");
    }

    private static String prettyName(String material) {
        Material m = Material.matchMaterial(material);
        return m != null ? VaultUtil.formatMaterialName(m) : material;
    }
}
