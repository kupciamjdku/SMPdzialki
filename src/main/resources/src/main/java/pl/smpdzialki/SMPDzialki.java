
package pl.smpdzialki;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.*;

public final class SMPDzialki extends JavaPlugin implements Listener {

    private final Map<UUID, Plot> plots = new HashMap<>();
    private File file;
    private YamlConfiguration data;

    private static final int GAP = 60;

    private static class Plot {
        UUID owner;
        String ownerName;
        String world;
        int minX, maxX, minZ, maxZ;
        Set<UUID> members = new HashSet<>();

        Plot(UUID owner, String ownerName, String world,
             int minX, int maxX, int minZ, int maxZ) {
            this.owner = owner;
            this.ownerName = ownerName;
            this.world = world;
            this.minX = minX;
            this.maxX = maxX;
            this.minZ = minZ;
            this.maxZ = maxZ;
        }

        boolean contains(Location loc) {
            return loc.getWorld() != null
                    && loc.getWorld().getName().equals(world)
                    && loc.getBlockX() >= minX
                    && loc.getBlockX() <= maxX
                    && loc.getBlockZ() >= minZ
                    && loc.getBlockZ() <= maxZ;
        }
    }

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        file = new File(getDataFolder(), "plots.yml");
        loadPlots();

        Bukkit.getPluginManager().registerEvents(this, this);
        Objects.requireNonNull(getCommand("dzialka")).setExecutor(this);

        getLogger().info("SMPDzialki uruchomiony!");
    }

    @Override
    public void onDisable() {
        savePlots();
    }

    private int getSize(Player p) {
        if (p.hasPermission("smpdzialki.mvip")) return 125;
        if (p.hasPermission("smpdzialki.svip")) return 100;
        if (p.hasPermission("smpdzialki.vip")) return 75;
        return 50;
    }

    private Plot getPlot(Location loc) {
        for (Plot plot : plots.values()) {
            if (plot.contains(loc)) return plot;
        }
        return null;
    }

    private Plot getOwnPlot(Player p) {
        for (Plot plot : plots.values()) {
            if (plot.owner.equals(p.getUniqueId())) return plot;
        }
        return null;
    }

    private boolean canBuild(Player p, Plot plot) {
        return p.hasPermission("smpdzialki.admin")
                || plot.owner.equals(p.getUniqueId())
                || plot.members.contains(p.getUniqueId());
    }

    private boolean hasSpace(World world, int minX, int maxX,
                             int minZ, int maxZ) {

        for (Plot plot : plots.values()) {
            if (!plot.world.equals(world.getName())) continue;

            int dx = Math.max(0, Math.max(
                    plot.minX - maxX - 1,
                    minX - plot.maxX - 1
            ));

            int dz = Math.max(0, Math.max(
                    plot.minZ - maxZ - 1,
                    minZ - plot.maxZ - 1
            ));

            if (Math.sqrt((double) dx * dx + (double) dz * dz) < GAP) {
                return false;
            }
        }
        return true;
    }

    private void createPlot(Player p) {
        if (getOwnPlot(p) != null) {
            p.sendMessage("§cMasz już działkę!");
            return;
        }

        World world = p.getWorld();
        int size = getSize(p);
        int x = p.getLocation().getBlockX();
        int z = p.getLocation().getBlockZ();

        int minX = x - (size - 1) / 2;
        int minZ = z - (size - 1) / 2;
        int maxX = minX + size - 1;
        int maxZ = minZ + size - 1;

        if (!hasSpace(world, minX, maxX, minZ, maxZ)) {
            p.sendMessage("§cZa blisko innej działki! Minimum 60 bloków odstępu.");
            return;
        }

        Plot plot = new Plot(
                p.getUniqueId(), p.getName(), world.getName(),
                minX, maxX, minZ, maxZ
        );

        plots.put(plot.owner, plot);
        savePlots();

        p.sendMessage("§aUtworzono działkę §e" + size + "x" + size + "§a!");
    }

    private void home(Player p) {
        Plot plot = getOwnPlot(p);

        if (plot == null) {
            p.sendMessage("§cNie masz działki!");
            return;
        }

        World world = Bukkit.getWorld(plot.world);
        if (world == null) return;

        int x = (plot.minX + plot.maxX) / 2;
        int z = (plot.minZ + plot.maxZ) / 2;

        Location loc = world.getHighestBlockAt(x, z)
                .getLocation().add(0.5, 1, 0.5);

        p.teleport(loc);
        p.sendMessage("§aTeleportowano na działkę!");
    }

    private void addMember(Player p, String name) {
        Plot plot = getOwnPlot(p);
        if (plot == null) {
            p.sendMessage("§cNie masz działki!");
            return;
        }

        Player target = Bukkit.getPlayerExact(name);
        if (target == null) {
            p.sendMessage("§cGracz musi być online!");
            return;
        }

        if (target.getUniqueId().equals(p.getUniqueId())
                || getOwnPlot(target) != null
                || plot.members.contains(target.getUniqueId())) {
            p.sendMessage("§cNie można dodać tego gracza!");
            return;
        }

        plot.members.add(target.getUniqueId());
        savePlots();

        p.sendMessage("§aDodano gracza §e" + target.getName());
        target.sendMessage("§aDodano cię do działki gracza §e" + p.getName());
    }

    private void removeMember(Player p, String name) {
        Plot plot = getOwnPlot(p);
        if (plot == null) {
            p.sendMessage("§cNie masz działki!");
            return;
        }

        Player target = Bukkit.getPlayerExact(name);
        if (target == null || !plot.members.remove(target.getUniqueId())) {
            p.sendMessage("§cGracz nie jest członkiem twojej działki!");
            return;
        }

        savePlots();

        p.sendMessage("§aUsunięto gracza §e" + target.getName());
        target.sendMessage("§cUsunięto cię z działki gracza §e" + p.getName());
    }

    private void deletePlot(Player p) {
        Plot plot = getOwnPlot(p);
        if (plot == null) {
            p.sendMessage("§cNie masz działki!");
            return;
        }

        plots.remove(plot.owner);
        savePlots();
        p.sendMessage("§aUsunięto twoją działkę!");
    }

    private void info(Player p) {
        Plot plot = getPlot(p.getLocation());

        if (plot == null) {
            p.sendMessage("§cNie stoisz na działce!");
            return;
        }

        p.sendMessage("§6Właściciel: §e" + plot.ownerName);
        p.sendMessage("§6Rozmiar: §e" +
                (plot.maxX - plot.minX + 1) + "x" +
                (plot.maxZ - plot.minZ + 1));
        p.sendMessage("§6Członkowie: §e" + plot.members.size());
    }

    @Override
    public boolean onCommand(org.bukkit.command.CommandSender sender,
                             org.bukkit.command.Command command,
                             String label, String[] args) {

        if (!(sender instanceof Player p)) {
            sender.sendMessage("Tylko gracze mogą używać tej komendy!");
            return true;
        }

        if (args.length == 0) {
            p.sendMessage("§6§lSMP DZIAŁKI");
            p.sendMessage("§e/dzialka zaloz");
            p.sendMessage("§e/dzialka dom");
            p.sendMessage("§e/dzialka dodaj <nick>");
            p.sendMessage("§e/dzialka wyrzuc <nick>");
            p.sendMessage("§e/dzialka usun");
            p.sendMessage("§e/dzialka info");
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "zaloz" -> createPlot(p);
            case "dom" -> home(p);
            case "info" -> info(p);
            case "usun" -> deletePlot(p);

            case "dodaj" -> {
                if (args.length < 2) {
                    p.sendMessage("§c/dzialka dodaj <nick>");
                } else addMember(p, args[1]);
            }

            case "wyrzuc" -> {
                if (args.length < 2) {
                    p.sendMessage("§c/dzialka wyrzuc <nick>");
                } else removeMember(p, args[1]);
            }

            default -> p.sendMessage("§cNieznana komenda!");
        }

        return true;
    }

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Plot plot = getPlot(e.getBlock().getLocation());
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cNie możesz niszczyć bloków na tej działce!");
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        Plot plot = getPlot(e.getBlock().getLocation());
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
            e.getPlayer().sendMessage("§cNie możesz stawiać bloków na tej działce!");
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Block block = e.getClickedBlock();
        if (block == null) return;

        Plot plot = getPlot(block.getLocation());
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        Plot plot = getPlot(e.getRightClicked().getLocation());
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBucketEmpty(PlayerBucketEmptyEvent e) {
        Location loc = e.getBlock()
                .getRelative(e.getBlockFace()).getLocation();
        Plot plot = getPlot(loc);
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBucketFill(PlayerBucketFillEvent e) {
        Plot plot = getPlot(e.getBlock().getLocation());
        if (plot != null && !canBuild(e.getPlayer(), plot)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> getPlot(b.getLocation()) != null);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        Plot plot = getPlot(e.getEntity().getLocation());
        if (plot != null && e.getDamager() instanceof Player p
                && !canBuild(p, plot)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onBurn(BlockBurnEvent e) {
        if (getPlot(e.getBlock().getLocation()) != null) {
            e.setCancelled(true);
        }
    }

    private void savePlots() {
        data = new YamlConfiguration();

        for (Plot plot : plots.values()) {
            String path = "plots." + plot.owner;

            data.set(path + ".ownerName", plot.ownerName);
            data.set(path + ".world", plot.world);
            data.set(path + ".minX", plot.minX);
            data.set(path + ".maxX", plot.maxX);
            data.set(path + ".minZ", plot.minZ);
            data.set(path + ".maxZ", plot.maxZ);

            List<String> members = plot.members.stream()
                    .map(UUID::toString).toList();

            data.set(path + ".members", members);
        }

        try {
            data.save(file);
        } catch (IOException e) {
            getLogger().severe("Nie udało się zapisać działek!");
            e.printStackTrace();
        }
    }

    private void loadPlots() {
        data = YamlConfiguration.loadConfiguration(file);

        if (data.getConfigurationSection("plots") == null) return;

        for (String key : data.getConfigurationSection("plots").getKeys(false)) {
            try {
                String path = "plots." + key;
                UUID owner = UUID.fromString(key);

                Plot plot = new Plot(
                        owner,
                        data.getString(path + ".ownerName", "Nieznany"),
                        data.getString(path + ".world", "world"),
                        data.getInt(path + ".minX"),
                        data.getInt(path + ".maxX"),
                        data.getInt(path + ".minZ"),
                        data.getInt(path + ".maxZ")
                );

                for (String member : data.getStringList(path + ".members")) {
                    plot.members.add(UUID.fromString(member));
                }

                plots.put(owner, plot);
            } catch (Exception e) {
                getLogger().warning("Błąd wczytywania działki " + key);
            }
        }

        getLogger().info("Wczytano " + plots.size() + " działek.");
    }
}
