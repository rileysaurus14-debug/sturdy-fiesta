package gg.arena.hg;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

public final class ArenaHG extends JavaPlugin implements Listener, CommandExecutor {
    private enum State { WAITING, COUNTDOWN, RUNNING }
    private enum Mutator { CLASSIC, LOW_GRAVITY, DOUBLE_DAMAGE, BLOOD_MOON }
    private enum MatchMode { HUNGER_GAMES, DUEL, FFA, TEAMS }
    private enum KitMode { SWORD, MACE, UHC, NETHPOT, AXE, VANILLA, SMP, POT, CRYSTAL }
    private MatchMode matchMode = MatchMode.HUNGER_GAMES;
    private KitMode kitMode = KitMode.SWORD;
    private final Map<UUID,Integer> teamIds = new HashMap<>();
    private final Map<UUID,KitMode> playerKits = new HashMap<>();
    private final Set<UUID> queued = new LinkedHashSet<>(), alive = new LinkedHashSet<>(), ai = new HashSet<>();
    private final Map<UUID,Integer> sponsorPoints = new HashMap<>();
    private final Map<String, String> traps = new HashMap<>();
    private NamespacedKey itemKey;
    private Location lobby, spawn;
    private State state = State.WAITING;
    private Mutator mutator = Mutator.CLASSIC;
    private BukkitTask ticker;
    private int seconds;
    private boolean grace;
    private boolean allowTraps = true;

    @Override public void onEnable() {
        itemKey = new NamespacedKey(this, "arena_item");
        saveDefaultConfig();
        if (getCommand("hg") != null) getCommand("hg").setExecutor(this);
        getServer().getPluginManager().registerEvents(this, this);
        lobby = getConfig().getLocation("lobby");
        spawn = getConfig().getLocation("spawn");
        try { matchMode = MatchMode.valueOf(getConfig().getString("default-mode","HUNGER_GAMES")); } catch(Exception ignored) {}
        try { kitMode = KitMode.valueOf(getConfig().getString("default-kit","SWORD")); } catch(Exception ignored) {}
        getLogger().info("ArenaHG enabled. /hg help");
    }
    @Override public void onDisable() {
        if (ticker != null) ticker.cancel();
        for (UUID id : new HashSet<>(alive)) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
    }

    private ItemStack custom(Material material, String name, String id, String lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + name);
        meta.setLore(List.of(ChatColor.GRAY + lore, ChatColor.DARK_GRAY + "ArenaHG item"));
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.STRING, id);
        stack.setItemMeta(meta);
        return stack;
    }
    private String itemId(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        return stack.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.STRING);
    }
    private void giveKit(Player p, String kit) {
        switch (kit.toLowerCase(Locale.ROOT)) {
            case "knife" -> p.getInventory().addItem(custom(Material.IRON_SWORD, "Combat Knife", "knife", "Quick melee blade."));
            case "throwing_knife" -> p.getInventory().addItem(custom(Material.SNOWBALL, "Throwing Knife", "throwing_knife", "Right-click to throw."));
            case "poison_knife" -> p.getInventory().addItem(custom(Material.IRON_SWORD, "Poison Knife", "poison_knife", "Poisons tribute targets."));
            case "spear" -> p.getInventory().addItem(custom(Material.TRIDENT, "District Spear", "spear", "A powerful ranged melee weapon."));
            case "mace" -> p.getInventory().addItem(custom(Material.MACE, "Capitol Maul", "mace", "Heavy impact weapon."));
            case "axe" -> p.getInventory().addItem(custom(Material.IRON_AXE, "Tribute Axe", "axe", "Reliable heavy weapon."));
            case "baton" -> p.getInventory().addItem(custom(Material.BLAZE_ROD, "Peacekeeper Baton", "baton", "Stuns on hit."));
            case "bow" -> { p.getInventory().addItem(new ItemStack(Material.BOW)); p.getInventory().addItem(new ItemStack(Material.ARROW, 16)); }
            case "blaster" -> p.getInventory().addItem(custom(Material.BLAZE_ROD, "Capitol Blaster", "blaster", "Right-click to launch a fiery energy orb."));
            case "grenade" -> p.getInventory().addItem(custom(Material.EGG, "Arena Grenade", "grenade", "Right-click to throw an explosive orb."));
            case "peacekeeper" -> {
                p.getInventory().setHelmet(custom(Material.IRON_HELMET, "Peacekeeper Helmet", "cosmetic", "Capitol issue."));
                p.getInventory().setChestplate(custom(Material.IRON_CHESTPLATE, "Peacekeeper Vest", "cosmetic", "Capitol issue."));
                p.getInventory().setLeggings(new ItemStack(Material.IRON_LEGGINGS));
                p.getInventory().setBoots(new ItemStack(Material.IRON_BOOTS));
            }
            case "mockingjay" -> p.getInventory().addItem(custom(Material.GOLD_NUGGET, "Mockingjay Pin", "cosmetic", "A symbol of hope."));
            case "nightlock" -> p.getInventory().addItem(custom(Material.SWEET_BERRIES, "Nightlock Berries", "nightlock", "Never eat these."));
            case "district_bread" -> p.getInventory().addItem(custom(Material.BREAD, "District Bread", "food", "A simple survival ration."));
            case "crackers" -> p.getInventory().addItem(custom(Material.COOKIE, "Crackers", "food", "A small survival ration."));
            case "forcefield" -> p.getInventory().addItem(custom(Material.AMETHYST_SHARD, "Forcefield Emitter", "forcefield", "Right-click a block to create a short barrier."));
            case "landmine", "fire_trap", "electric_trap", "poison_trap" -> p.getInventory().addItem(custom(Material.TRIPWIRE_HOOK, kit.replace('_',' '), kit, "Place on a block to arm an arena hazard."));
            default -> p.sendMessage("§cUnknown item. Try knife, throwing_knife, poison_knife, spear, mace, axe, baton, bow, blaster, grenade, peacekeeper, mockingjay, nightlock, district_bread, crackers, forcefield, landmine, fire_trap, electric_trap, poison_trap.");
        }
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) {
            sender.sendMessage("§6ArenaHG §7| Player: /hg join, leave, solo [AI], modes, kit <kit> §8| §cAdmin: start, stop, mode, give, rule, traps, event, setlobby, setspawn");
            return true;
        }
        String sub=a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("setlobby") || sub.equals("setspawn")) {
            if (!(sender instanceof Player p) || !sender.hasPermission("arenahg.admin")) return true;
            if (sub.equals("setlobby")) lobby=p.getLocation(); else spawn=p.getLocation();
            getConfig().set(sub.equals("setlobby")?"lobby":"spawn",p.getLocation()); saveConfig();
            p.sendMessage("§a"+sub+" saved."); return true;
        }
        if (sub.equals("join")) {
            if (!(sender instanceof Player p)) return true;
            if (state==State.RUNNING) { p.sendMessage("§cMatch already running."); return true; }
            queued.add(p.getUniqueId()); sponsorPoints.putIfAbsent(p.getUniqueId(),0);
            if(lobby!=null)p.teleport(lobby);
            Bukkit.broadcastMessage("§e"+p.getName()+" joined the queue §7("+queued.size()+").");
            maybeCountdown(); return true;
        }
        if (sub.equals("leave")) {
            if(sender instanceof Player p){queued.remove(p.getUniqueId());alive.remove(p.getUniqueId());p.setGameMode(GameMode.SURVIVAL);if(lobby!=null)p.teleport(lobby);checkWinner();}
            return true;
        }
        if (sub.equals("start")) { if(sender.hasPermission("arenahg.admin"))startRound(); return true; }
        if (sub.equals("stop")) { if(sender.hasPermission("arenahg.admin"))endRound(null); return true; }
        if (sub.equals("solo")) {
            if (!(sender instanceof Player p)) return true;
            if (!p.hasPermission("arenahg.solo")) { p.sendMessage("§cYou don't have permission to use solo mode."); return true; }
            if(state==State.RUNNING){p.sendMessage("§cA match is already running.");return true;}
            queued.clear(); queued.add(p.getUniqueId());
            int count= a.length>1?parseInt(a[1],5):getConfig().getInt("solo-ai-count",5);
            startRound(); spawnAI(Math.max(1,Math.min(24,count))); return true;
        }
        if (sub.equals("give")) {
            if(!sender.hasPermission("arenahg.admin") || a.length<2)return true;
            Player target=a.length>2?Bukkit.getPlayerExact(a[2]):(sender instanceof Player p?p:null);
            if(target==null){sender.sendMessage("§cPlayer not found.");return true;}
            giveKit(target,a[1]); return true;
        }
        if (sub.equals("rule")) {
            if(!sender.hasPermission("arenahg.admin")||a.length<3)return true;
            String key=a[1].toLowerCase(Locale.ROOT), value=a[2];
            if(!Set.of("min-players","countdown-seconds","grace-seconds","round-seconds","solo-ai-count","starting-health","starting-food","border-size","allow-sponsors").contains(key)){sender.sendMessage("§cUnknown rule.");return true;}
            Object parsed;
            if(key.equals("allow-sponsors")) parsed=Boolean.parseBoolean(value); else parsed=parseInt(value,-1);
            if(parsed instanceof Integer n && n<1){sender.sendMessage("§cValue must be a positive number.");return true;}
            getConfig().set("rules."+key,parsed);saveConfig();sender.sendMessage("§aRule updated: "+key+" = "+parsed);return true;
        }
        if(sub.equals("mode")&&a.length>1){
            if(!sender.hasPermission("arenahg.admin"))return true;
            try{matchMode=a[1].equalsIgnoreCase("hg")?MatchMode.HUNGER_GAMES:MatchMode.valueOf(a[1].toUpperCase(Locale.ROOT));}
            catch(IllegalArgumentException ex){sender.sendMessage("§cModes: hg, duel, ffa, teams");return true;}
            getConfig().set("default-mode",matchMode.name());saveConfig();
            sender.sendMessage("§aDefault match mode set to "+matchMode+".");return true;
        }
        if(sub.equals("kit")){
            if(a.length==1){
                if(sender instanceof Player p) p.sendMessage("§eYour kit: §f"+playerKits.getOrDefault(p.getUniqueId(),kitMode)+" §7| /hg kit <sword|mace|uhc|nethpot|axe|vanilla|smp|pot|crystal>");
                else sender.sendMessage("§eDefault kit: §f"+kitMode);
                return true;
            }
            KitMode selected;
            try{selected=KitMode.valueOf(a[1].toUpperCase(Locale.ROOT));}
            catch(IllegalArgumentException ex){sender.sendMessage("§cKits: sword, mace, uhc, nethpot, axe, vanilla, smp, pot, crystal");return true;}
            if(sender instanceof Player p && !p.hasPermission("arenahg.admin")){
                if(!p.hasPermission("arenahg.kit")){p.sendMessage("§cYou don't have permission to select a kit.");return true;}
                playerKits.put(p.getUniqueId(),selected);
                p.sendMessage("§aYour practice kit is now §f"+selected+"§a. It will be used in your next practice match.");
                return true;
            }
            if(!sender.hasPermission("arenahg.admin")){sender.sendMessage("§cOnly admins can change the server's default kit.");return true;}
            kitMode=selected;getConfig().set("default-kit",kitMode.name());saveConfig();
            sender.sendMessage("§aDefault PvP kit set to "+kitMode+".");return true;
        }
        if(sub.equals("modes")){
            sender.sendMessage("§6Modes: §fHUNGER_GAMES, DUEL, FFA, TEAMS");
            sender.sendMessage("§6PvP kits: §fSWORD, MACE, UHC, NETHPOT, AXE, VANILLA, SMP, POT, CRYSTAL");
            return true;
        }
        if(sub.equals("trapson")||sub.equals("trapsoff")){if(sender.hasPermission("arenahg.admin")){allowTraps=sub.equals("trapson");sender.sendMessage("§aArena traps "+(allowTraps?"enabled":"disabled"));}return true;}
        if(sub.equals("event")&&a.length>1&&sender.hasPermission("arenahg.admin")){
            if(a[1].equalsIgnoreCase("bloodmoon")){mutator=Mutator.BLOOD_MOON;Bukkit.broadcastMessage("§4☾ BLOOD MOON! §cThe arena grows more dangerous.");}
            else if(a[1].equalsIgnoreCase("supplydrop")){for(Player p:Bukkit.getOnlinePlayers())if(alive.contains(p.getUniqueId()))p.getWorld().dropItemNaturally(p.getLocation().add(0,2,0),new ItemStack(Material.GOLDEN_APPLE));Bukkit.broadcastMessage("§6A Capitol supply drop has arrived!");}
            return true;
        }
        sender.sendMessage("§cUnknown command. /hg help");return true;
    }
    private int parseInt(String s,int fallback){try{return Integer.parseInt(s);}catch(Exception e){return fallback;}}
    private int ruleInt(String key,int fallback){return getConfig().getInt("rules."+key,getConfig().getInt(key,fallback));}
    private void maybeCountdown(){
        if(state!=State.WAITING||queued.size()<ruleInt("min-players",2))return;
        state=State.COUNTDOWN;seconds=ruleInt("countdown-seconds",15);
        ticker=Bukkit.getScheduler().runTaskTimer(this,()->{
            if(queued.size()<ruleInt("min-players",2)){state=State.WAITING;ticker.cancel();return;}
            if(seconds<=0){ticker.cancel();startRound();return;}
            if(seconds<=5||seconds%5==0)Bukkit.broadcastMessage("§eThe Games begin in "+seconds+" seconds!");seconds--;
        },0L,20L);
    }
    private void startRound(){
        if(ticker!=null)ticker.cancel();
        if(queued.isEmpty()){state=State.WAITING;return;}
        if(matchMode==MatchMode.DUEL && queued.size()!=2){Bukkit.broadcastMessage("§cDuel mode needs exactly 2 players.");state=State.WAITING;return;}
        if(matchMode==MatchMode.TEAMS && queued.size()<4){Bukkit.broadcastMessage("§cTeams mode needs at least 4 players.");state=State.WAITING;return;}
        state=State.RUNNING;alive.clear();ai.clear();teamIds.clear();alive.addAll(queued);queued.clear();grace=true;traps.clear();
        List<String> opts=getConfig().getStringList("mutators");
        String selected=opts.isEmpty()?"CLASSIC":opts.get(new Random().nextInt(opts.size()));
        try{mutator=Mutator.valueOf(selected.toUpperCase(Locale.ROOT));}catch(Exception ex){mutator=Mutator.CLASSIC;}
        int duration=ruleInt("round-seconds",900);
        for(UUID id:alive){Player p=Bukkit.getPlayer(id);if(p==null)continue;
            p.setGameMode(GameMode.SURVIVAL);p.getInventory().clear();p.setHealth(Math.min(20,ruleInt("starting-health",20)));p.setFoodLevel(ruleInt("starting-food",20));
            if(spawn!=null){double angle=2*Math.PI*new ArrayList<>(alive).indexOf(id)/Math.max(1,alive.size());p.teleport(spawn.clone().add(Math.cos(angle)*4,2,Math.sin(angle)*4));}
            if(matchMode!=MatchMode.HUNGER_GAMES) {
                applyPracticeKit(p,playerKits.getOrDefault(id,kitMode));
                p.setHealth(20);p.setFoodLevel(20);
            }
            p.sendTitle(matchMode==MatchMode.HUNGER_GAMES?"§cTHE GAMES":"§b"+matchMode.name(), "§7Kit: "+playerKits.getOrDefault(id,kitMode)+" | Mutator: "+mutator,10,50,10);
            if(mutator==Mutator.LOW_GRAVITY)p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST,duration*20,1));
        }
        if(matchMode==MatchMode.TEAMS){
            int index=0;for(UUID id:alive)teamIds.put(id,index++%2);
            Bukkit.broadcastMessage("§bTeams mode: §9Blue §7vs §cRed!");
        }
        if(spawn!=null){World w=spawn.getWorld();w.getWorldBorder().setCenter(spawn);w.getWorldBorder().setSize(ruleInt("border-size",250));}
        Bukkit.broadcastMessage("§6§lTHE HUNGER GAMES §e| Mutator: "+mutator);
        Bukkit.getScheduler().runTaskLater(this,()->{grace=false;Bukkit.broadcastMessage("§cGrace period ended. SURVIVE!");},ruleInt("grace-seconds",10)*20L);
        seconds=duration;
        ticker=Bukkit.getScheduler().runTaskTimer(this,()->{
            if(state!=State.RUNNING){ticker.cancel();return;}
            if(--seconds<=0){endRound(null);return;}
            if(seconds%60==0)Bukkit.broadcastMessage("§e"+(seconds/60)+" minutes remain!");
            checkWinner();
        },20L,20L);
    }
    private void applyPracticeKit(Player p,KitMode kit){
        p.getInventory().clear();p.getInventory().setArmorContents(null);
        switch(kit){
            case SWORD -> {p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD),new ItemStack(Material.COOKED_BEEF,16));p.getInventory().setArmorContents(new ItemStack[]{new ItemStack(Material.IRON_BOOTS),new ItemStack(Material.IRON_LEGGINGS),new ItemStack(Material.IRON_CHESTPLATE),new ItemStack(Material.IRON_HELMET)});}
            case MACE -> {p.getInventory().addItem(new ItemStack(Material.MACE),new ItemStack(Material.WIND_CHARGE,16),new ItemStack(Material.ENDER_PEARL,4));p.getInventory().setArmorContents(diamondArmor());}
            case UHC -> {p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD),new ItemStack(Material.BOW),new ItemStack(Material.ARROW,32),new ItemStack(Material.GOLDEN_APPLE,6),new ItemStack(Material.WATER_BUCKET),new ItemStack(Material.LAVA_BUCKET));p.getInventory().setArmorContents(diamondArmor());}
            case NETHPOT -> {p.getInventory().addItem(new ItemStack(Material.NETHERITE_SWORD),new ItemStack(Material.SPLASH_POTION,16),new ItemStack(Material.ENDER_PEARL,16));p.getInventory().setArmorContents(netheriteArmor());}
            case AXE -> {p.getInventory().addItem(new ItemStack(Material.DIAMOND_AXE),new ItemStack(Material.SHIELD),new ItemStack(Material.GOLDEN_APPLE,8));p.getInventory().setArmorContents(diamondArmor());}
            case VANILLA -> {p.getInventory().addItem(new ItemStack(Material.IRON_SWORD),new ItemStack(Material.BOW),new ItemStack(Material.ARROW,16));}
            case SMP -> {p.getInventory().addItem(new ItemStack(Material.NETHERITE_SWORD),new ItemStack(Material.BOW),new ItemStack(Material.ARROW,32),new ItemStack(Material.GOLDEN_APPLE,4),new ItemStack(Material.COBWEB,8),new ItemStack(Material.ENDER_PEARL,8));p.getInventory().setArmorContents(netheriteArmor());}
            case POT -> {p.getInventory().addItem(new ItemStack(Material.DIAMOND_SWORD),new ItemStack(Material.SPLASH_POTION,32),new ItemStack(Material.ENDER_PEARL,16));p.getInventory().setArmorContents(diamondArmor());}
            case CRYSTAL -> {p.getInventory().addItem(new ItemStack(Material.OBSIDIAN,64),new ItemStack(Material.END_CRYSTAL,64),new ItemStack(Material.TOTEM_OF_UNDYING,2),new ItemStack(Material.NETHERITE_SWORD),new ItemStack(Material.GOLDEN_APPLE,16));p.getInventory().setArmorContents(netheriteArmor());}
        }
    }
    private ItemStack[] diamondArmor(){return new ItemStack[]{new ItemStack(Material.DIAMOND_BOOTS),new ItemStack(Material.DIAMOND_LEGGINGS),new ItemStack(Material.DIAMOND_CHESTPLATE),new ItemStack(Material.DIAMOND_HELMET)};}
    private ItemStack[] netheriteArmor(){return new ItemStack[]{new ItemStack(Material.NETHERITE_BOOTS),new ItemStack(Material.NETHERITE_LEGGINGS),new ItemStack(Material.NETHERITE_CHESTPLATE),new ItemStack(Material.NETHERITE_HELMET)};}

    private void spawnAI(int count){
        if(spawn==null){Bukkit.broadcastMessage("§cSet an arena spawn with /hg setspawn before using solo mode.");return;}
        World w=spawn.getWorld();
        for(int i=0;i<count;i++){
            double angle=2*Math.PI*i/count;Location at=spawn.clone().add(Math.cos(angle)*7,1,Math.sin(angle)*7);
            Zombie z=(Zombie)w.spawnEntity(at,EntityType.ZOMBIE);
            z.setCustomName("§cAI Tribute "+(i+1));z.setCustomNameVisible(true);z.setAdult();z.setRemoveWhenFarAway(false);
            z.getEquipment().setItemInMainHand(new ItemStack(i%2==0?Material.IRON_SWORD:Material.BOW));
            z.getEquipment().setHelmet(new ItemStack(Material.LEATHER_HELMET));
            z.getEquipment().setItemInMainHandDropChance(0f);z.getEquipment().setHelmetDropChance(0f);
            ai.add(z.getUniqueId());alive.add(z.getUniqueId());
        }
        Bukkit.broadcastMessage("§d"+count+" AI tributes have entered the arena!");
    }
    @EventHandler public void onDeath(PlayerDeathEvent e){
        Player p=e.getEntity();if(!alive.remove(p.getUniqueId()))return;
        e.setDeathMessage("§c☠ §f"+p.getName()+" §7has been eliminated!");p.setGameMode(GameMode.SPECTATOR);
        rewardSpectators();Bukkit.broadcastMessage("§6CANNON! §7"+p.getName()+" has fallen.");Bukkit.getScheduler().runTask(this,this::checkWinner);
    }
    @EventHandler public void onEntityDeath(EntityDeathEvent e){
        UUID id=e.getEntity().getUniqueId();if(!ai.remove(id))return;
        alive.remove(id);e.getDrops().clear();e.setDroppedExp(0);
        Bukkit.broadcastMessage("§6CANNON! §7"+e.getEntity().getName()+" has fallen.");rewardSpectators();checkWinner();
    }
    private void rewardSpectators(){
        for(Player p:Bukkit.getOnlinePlayers())if(!alive.contains(p.getUniqueId()))sponsorPoints.merge(p.getUniqueId(),1,Integer::sum);
    }
    @EventHandler public void onDamage(EntityDamageEvent e){
        if(!(e.getEntity() instanceof Player p)||!alive.contains(p.getUniqueId()))return;
        if(grace){e.setCancelled(true);return;}
        if(mutator==Mutator.DOUBLE_DAMAGE)e.setDamage(e.getDamage()*2);
        if(mutator==Mutator.BLOOD_MOON&&e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK)e.setDamage(e.getDamage()*1.5);
    }
    @EventHandler public void onHit(EntityDamageByEntityEvent e){
        if(e.getEntity() instanceof Player victim && e.getDamager() instanceof Player attacker
                && matchMode==MatchMode.TEAMS
                && Objects.equals(teamIds.get(victim.getUniqueId()),teamIds.get(attacker.getUniqueId()))){
            e.setCancelled(true);return;
        }
        if(!(e.getEntity() instanceof LivingEntity target))return;
        if(e.getDamager() instanceof Player attacker){
            String id=itemId(attacker.getInventory().getItemInMainHand());
            if("poison_knife".equals(id))target.addPotionEffect(new PotionEffect(PotionEffectType.POISON,100,0));
            if("baton".equals(id))target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,50,5));
            if("mace".equals(id))e.setDamage(e.getDamage()*1.5);
            if("knife".equals(id)||"spear".equals(id))e.setDamage(e.getDamage()*1.2);
        }
        if(e.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter){
            String id=projectile.getPersistentDataContainer().get(itemKey,PersistentDataType.STRING);
            if("throwing_knife".equals(id)){e.setDamage(7);target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,30,0));}
        }
    }
    @EventHandler public void onInteract(PlayerInteractEvent e){
        if(e.getHand()==null||e.getHand().name().equals("OFF_HAND"))return;
        ItemStack held=e.getItem();String id=itemId(held);if(id==null)return;
        if(id.equals("blaster")||id.equals("grenade")||id.equals("throwing_knife")){
            if(e.getAction()!=Action.RIGHT_CLICK_AIR&&e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
            e.setCancelled(true);
            if(id.equals("blaster")){Fireball f=e.getPlayer().launchProjectile(Fireball.class);f.setIsIncendiary(false);f.setYield(1.2f);}
            else if(id.equals("grenade")){Snowball ball=e.getPlayer().launchProjectile(Snowball.class);ball.getPersistentDataContainer().set(itemKey,PersistentDataType.STRING,"grenade");}
            else {Snowball ball=e.getPlayer().launchProjectile(Snowball.class);ball.getPersistentDataContainer().set(itemKey,PersistentDataType.STRING,"throwing_knife");}
            if(held.getAmount()>1)held.setAmount(held.getAmount()-1);else e.getPlayer().getInventory().setItemInMainHand(null);
        } else if(id.endsWith("_trap")||id.equals("landmine")){
            if(!allowTraps||e.getClickedBlock()==null||e.getAction()!=Action.RIGHT_CLICK_BLOCK)return;
            e.setCancelled(true);Block b=e.getClickedBlock().getRelative(e.getBlockFace());
            if(!b.getType().isAir())return;
            b.setType(Material.LIGHT_WEIGHTED_PRESSURE_PLATE);traps.put(locKey(b.getLocation()),id);
            held.setAmount(held.getAmount()-1);e.getPlayer().sendMessage("§aTrap armed.");
        } else if(id.equals("forcefield")&&e.getClickedBlock()!=null&&e.getAction()==Action.RIGHT_CLICK_BLOCK){
            e.setCancelled(true);Block b=e.getClickedBlock().getRelative(e.getBlockFace());if(b.getType().isAir()){b.setType(Material.GLASS);Bukkit.getScheduler().runTaskLater(this,()->{if(b.getType()==Material.GLASS)b.setType(Material.AIR);},100L);held.setAmount(held.getAmount()-1);}
        }
    }
    private String locKey(Location l){return l.getWorld().getName()+":"+l.getBlockX()+":"+l.getBlockY()+":"+l.getBlockZ();}
    @EventHandler public void onMove(PlayerMoveEvent e){
        if(!allowTraps||e.getTo()==null||e.getFrom().getBlockX()==e.getTo().getBlockX()&&e.getFrom().getBlockY()==e.getTo().getBlockY()&&e.getFrom().getBlockZ()==e.getTo().getBlockZ())return;
        Player p=e.getPlayer();if(!alive.contains(p.getUniqueId()))return;
        Block b=e.getTo().getBlock().getRelative(BlockFace.DOWN);String trap=traps.remove(locKey(b.getLocation()));if(trap==null)return;
        b.setType(Material.AIR);
        switch(trap){
            case "landmine" -> {p.damage(8);p.getWorld().createExplosion(p.getLocation(),2f,false,false);}
            case "fire_trap" -> {p.setFireTicks(100);p.damage(3);}
            case "electric_trap" -> {p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,100,4));p.damage(4);p.getWorld().strikeLightningEffect(p.getLocation());}
            case "poison_trap" -> {p.addPotionEffect(new PotionEffect(PotionEffectType.POISON,160,1));p.damage(2);}
        }
        Bukkit.broadcastMessage("§c⚠ "+p.getName()+" triggered an arena trap!");
    }
    @EventHandler public void onProjectileHit(ProjectileHitEvent e){
        Projectile projectile=e.getEntity();
        String id=projectile.getPersistentDataContainer().get(itemKey,PersistentDataType.STRING);
        if("grenade".equals(id)){
            projectile.getWorld().createExplosion(projectile.getLocation(),2.5f,false,false);
            projectile.remove();
        }
    }
    @EventHandler public void onConsume(PlayerItemConsumeEvent e){
        String id=itemId(e.getItem());if("nightlock".equals(id)){Bukkit.getScheduler().runTask(this,()->{e.getPlayer().setHealth(0);});}
        if("food".equals(id)){e.getPlayer().setFoodLevel(Math.min(20,e.getPlayer().getFoodLevel()+4));}
    }
    @EventHandler public void onQuit(PlayerQuitEvent e){
        UUID id=e.getPlayer().getUniqueId();queued.remove(id);
        if(alive.remove(id)){Entity ent=Bukkit.getEntity(id);if(ent!=null)ent.remove();Bukkit.broadcastMessage("§7"+e.getPlayer().getName()+" disconnected and was eliminated.");checkWinner();}
    }
    private void checkWinner(){
        if(state!=State.RUNNING)return;
        if(matchMode==MatchMode.TEAMS && alive.size()>1){
            Set<Integer> remaining=new HashSet<>();
            for(UUID id:alive)if(teamIds.containsKey(id))remaining.add(teamIds.get(id));
            if(remaining.size()>1)return;
            if(remaining.size()==1){
                int winningTeam=remaining.iterator().next();
                Bukkit.broadcastMessage("§6§lVICTORY! §eTeam "+(winningTeam==0?"Blue":"Red")+" wins!");
                endRound(null);return;
            }
        } else if(alive.size()>1)return;
        Player winner=null;
        for(UUID id:alive){Player p=Bukkit.getPlayer(id);if(p!=null){winner=p;break;}}
        endRound(winner);
    }
    private void endRound(Player winner){
        if(ticker!=null)ticker.cancel();
        if(winner!=null)Bukkit.broadcastMessage("§6§lVICTOR! §e"+winner.getName()+" wins "+matchMode+"!");
        else Bukkit.broadcastMessage("§6The "+matchMode+" match has ended.");
        for(UUID id:new HashSet<>(alive)){Entity ent=Bukkit.getEntity(id);if(ent instanceof Player p){p.setGameMode(GameMode.SURVIVAL);p.getInventory().clear();if(lobby!=null)p.teleport(lobby);}else if(ent!=null)ent.remove();}
        for(Player p:Bukkit.getOnlinePlayers())if(p.getGameMode()==GameMode.SPECTATOR){p.setGameMode(GameMode.SURVIVAL);p.getInventory().clear();if(lobby!=null)p.teleport(lobby);}
        alive.clear();ai.clear();queued.clear();traps.clear();teamIds.clear();grace=false;state=State.WAITING;
    }
}
