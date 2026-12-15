package org.pawling.among;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.generator.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import net.kyori.adventure.text.Component;
import io.papermc.paper.event.player.AsyncChatEvent;

public class AmongEveryone extends JavaPlugin implements Listener {
 enum Phase{LOBBY,PLAY,DISCUSS,VOTE,END}
 enum Role{CREW,HEALER,IMPOSTER}
 static final String[] TASK={"Asteroids","Engine alignment","Memory lights","Matching wires","Clear vents"};
 static final Material[] STATION={Material.TARGET,Material.LODESTONE,Material.SEA_LANTERN,Material.CRAFTING_TABLE,Material.IRON_TRAPDOOR};
 static final Material[] COLOR={Material.RED_STAINED_GLASS_PANE,Material.BLUE_STAINED_GLASS_PANE,Material.YELLOW_STAINED_GLASS_PANE,Material.GREEN_STAINED_GLASS_PANE};
 static class Member{Role role;boolean alive=true,revived,healUsed,meetingUsed;long killAt;BitSet done=new BitSet(15);Member(Role r){role=r;}}
 static class Puzzle{Inventory inv;int station,kind,progress,selected=-1;int[] pattern=new int[4];BitSet targets=new BitSet(27);boolean showing;Puzzle(int n,Inventory i){station=n;kind=n%5;inv=i;}}
 final Map<UUID,Member> members=new LinkedHashMap<>();
 final Set<UUID> lobby=new LinkedHashSet<>(),mute=ConcurrentHashMap.newKeySet();
 final Map<UUID,UUID> bodies=new HashMap<>(),votes=new HashMap<>();
 final Map<UUID,Puzzle> puzzles=new HashMap<>();
 final Map<UUID,Inventory> menus=new HashMap<>();
 List<UUID> candidates=List.of();
 final Random rng=new Random();final Set<Integer> repairs=new HashSet<>();
 World world;Phase phase=Phase.LOBBY;int countdown=20,timer,remaining,sabotage;long sabotageReady;
 @Override public void onEnable(){
  world=new WorldCreator("among_ship").generator(new Ship()).createWorld();if(world==null)throw new IllegalStateException("Ship unavailable");
  world.setGameRule(GameRule.DO_MOB_SPAWNING,false);world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE,false);world.setGameRule(GameRule.DO_WEATHER_CYCLE,false);world.setGameRule(GameRule.DO_FIRE_TICK,false);world.setGameRule(GameRule.KEEP_INVENTORY,true);world.setTime(18000);world.setPVP(true);world.setDifficulty(Difficulty.PEACEFUL);world.setSpawnLocation(40,65,57);world.getWorldBorder().setCenter(40,32);world.getWorldBorder().setSize(90);
  for(Entity e:world.getEntities())if(e.getScoreboardTags().contains("among_body"))e.remove();
  Bukkit.getPluginManager().registerEvents(this,this);Bukkit.getScheduler().runTaskTimer(this,this::tick,20,20);for(Player p:Bukkit.getOnlinePlayers())join(p);
 }
 @Override public void onDisable(){clearBodies();for(Player p:world.getPlayers()){p.closeInventory();p.getInventory().clear();p.setGameMode(GameMode.ADVENTURE);for(Player q:world.getPlayers())p.showPlayer(this,q);}}
 static class Ship extends ChunkGenerator{
  @Override public void generateNoise(WorldInfo w,Random r,int cx,int cz,ChunkData d){
   Material[] floors={Material.GRAY_CONCRETE,Material.POLISHED_ANDESITE,Material.LIGHT_GRAY_CONCRETE,Material.CYAN_TERRACOTTA,Material.SMOOTH_STONE};
   for(int x=0;x<16;x++)for(int z=0;z<16;z++){int a=cx*16+x,b=cz*16+z;if(a<0||a>=80||b<0||b>=64)continue;int u=a%16,v=b%16,col=a/16;
    boolean room=b<48&&u>=2&&u<=13&&v>=2&&v<=13;
    boolean wall=room&&(u==2||u==13||v==2||v==13)&&!((u==7||u==8)&&(v==2||v==13))&&!((v==7||v==8)&&(u==2||u==13));
    d.setBlock(x,63,z,Material.BEDROCK);d.setBlock(x,64,z,room?floors[col]:Material.POLISHED_DEEPSLATE);d.setBlock(x,70,z,u%8==4&&v%8==4?Material.SEA_LANTERN:Material.IRON_BLOCK);
    if(wall||a==0||a==79||b==0||b==63)for(int y=65;y<70;y++)d.setBlock(x,y,z,y==68?Material.CYAN_STAINED_GLASS:Material.IRON_BLOCK);
    if(b<48&&u==8&&v==8)d.setBlock(x,65,z,STATION[col]);
    if(a==40&&b==54)d.setBlock(x,65,z,Material.BELL);
    if((a==8||a==72)&&b==56)d.setBlock(x,65,z,Material.REDSTONE_BLOCK);
    if(b>=50&&b<=60&&a>=35&&a<=44&&(b==50||b==60))d.setBlock(x,64,z,Material.BLUE_CONCRETE);
   }
  }
 }
 Location at(double x,double z){return new Location(world,x,65,z);}
 Player p(UUID id){return Bukkit.getPlayer(id);}
 Member m(Player p){return members.get(p.getUniqueId());}
 boolean live(Player p){return p.getWorld()==world&&m(p)!=null&&m(p).alive;}
 void msg(String s){for(Player p:world.getPlayers())p.sendMessage("§b[Among Everyone] §f"+s);}
 void bar(Player p,String s){p.sendActionBar(Component.text(s));}
 void title(Player p,String a,String b){p.sendTitle(a,b,5,50,10);}
 ItemStack item(Material mat,String name){ItemStack i=new ItemStack(mat);var meta=i.getItemMeta();meta.setDisplayName(name);i.setItemMeta(meta);return i;}
 void prepare(Player p){p.closeInventory();p.setGameMode(GameMode.ADVENTURE);p.getInventory().clear();p.setHealth(20);p.setFoodLevel(20);p.setFireTicks(0);}
 void kit(Player p,Member m){p.getInventory().clear();if(m.role==Role.IMPOSTER)p.getInventory().setItem(8,item(Material.IRON_SWORD,"§cEliminate"));if(m.role==Role.HEALER&&!m.healUsed)p.getInventory().setItem(8,item(Material.SPLASH_POTION,"§eRevival"));p.getInventory().setHeldItemSlot(0);}
 void join(Player p){UUID id=p.getUniqueId();if(members.containsKey(id)&&phase!=Phase.LOBBY)return;prepare(p);p.teleport(at(40.5,58.5));lobby.add(id);mute.remove(id);if(phase!=Phase.LOBBY){p.setGameMode(GameMode.SPECTATOR);mute.add(id);p.sendMessage("Round in progress. Next round soon.");}else title(p,"§bAMONG EVERYONE","Wait in the cafeteria");}
 @EventHandler public void joinEvent(PlayerJoinEvent e){Bukkit.getScheduler().runTask(this,()->{Player p=e.getPlayer();if(p.isOnline()){if(members.containsKey(p.getUniqueId())){prepare(p);p.teleport(at(40.5,58.5));p.setGameMode(GameMode.SPECTATOR);mute.add(p.getUniqueId());}else join(p);}});}
 @EventHandler public void quit(PlayerQuitEvent e){UUID id=e.getPlayer().getUniqueId();lobby.remove(id);Member m=members.get(id);if(m!=null)m.alive=false;puzzles.remove(id);menus.remove(id);votes.remove(id);mute.remove(id);if(phase==Phase.PLAY)win();}
 @Override public boolean onCommand(CommandSender s,Command c,String label,String[] a){if(!(s instanceof Player p))return true;if(a.length>0&&a[0].equalsIgnoreCase("leave")){lobby.remove(p.getUniqueId());if(live(p))eliminate(p,false);else{p.setGameMode(GameMode.SPECTATOR);mute.add(p.getUniqueId());}win();}else if(phase==Phase.LOBBY)join(p);else if(phase==Phase.VOTE&&menus.containsKey(p.getUniqueId())&&!votes.containsKey(p.getUniqueId()))p.openInventory(menus.get(p.getUniqueId()));else p.sendMessage("Wait for next round.");return true;}
 void begin(){List<UUID> ids=new ArrayList<>(lobby);ids.removeIf(id->p(id)==null);if(ids.size()<4)return;Collections.shuffle(ids,rng);members.clear();mute.clear();phase=Phase.PLAY;remaining=720;sabotage=0;sabotageReady=System.currentTimeMillis()+45000;int imps=ids.size()>=8?2:1;
  for(int i=0;i<ids.size();i++){UUID id=ids.get(i);Player p=p(id);Member m=new Member(i<imps?Role.IMPOSTER:i==imps?Role.HEALER:Role.CREW);m.killAt=System.currentTimeMillis()+20000;members.put(id,m);prepare(p);p.teleport(at(36.5+i%8,56.5+i/8));kit(p,m);}
  for(UUID id:ids){Player p=p(id);Member m=members.get(id);title(p,m.role==Role.IMPOSTER?"§cIMPOSTER":m.role==Role.HEALER?"§eHEALER":"§bCREWMATE",m.role==Role.IMPOSTER?"Eliminate the crew":"Repair 15 stations");if(m.role==Role.IMPOSTER)for(UUID o:ids)if(!id.equals(o)&&members.get(o).role==Role.IMPOSTER)p.sendMessage("§cPartner: "+p(o).getName());}
 }
 void tick(){switch(phase){
  case LOBBY->{if(lobby.size()<4)countdown=20;else if(--countdown<=0){begin();return;}for(UUID id:lobby)if(p(id)!=null)bar(p(id),lobby.size()<4?"Waiting for 4 players":"Starting in "+countdown+"s");}
  case END->{if(--timer<=0){phase=Phase.LOBBY;countdown=20;members.clear();lobby.clear();mute.clear();for(Player p:world.getPlayers()){for(Player q:world.getPlayers())p.showPlayer(this,q);join(p);}}}
  case DISCUSS->{for(Player p:world.getPlayers())bar(p,"Discuss: "+timer+"s");if(--timer<=0)vote();}
  case VOTE->{for(Player p:world.getPlayers())bar(p,"Vote: "+timer+"s");if(--timer<=0||votes.size()>=members.values().stream().filter(m->m.alive&&!m.revived).count())resolve();}
  case PLAY->{if(--remaining<=0){end("§cIMPOSTERS WIN","Time expired");return;}if(sabotage>0&&--sabotage==0){end("§cIMPOSTERS WIN","Reactor failure");return;}int done=0,total=0;for(Member m:members.values())if(m.alive&&m.role!=Role.IMPOSTER){done+=m.done.cardinality();total+=15;}for(Player p:world.getPlayers()){Member m=m(p);String hud="Tasks "+done+"/"+total+" | "+remaining/60+":"+String.format("%02d",remaining%60);if(m!=null&&m.alive&&m.role==Role.IMPOSTER)hud+=" | Kill "+Math.max(0,(m.killAt-System.currentTimeMillis()+999)/1000)+"s";bar(p,sabotage>0?"REACTOR "+sabotage+"s | Repair both red stations":hud);}win();}
 }}
 void win(){if(phase!=Phase.PLAY)return;int i=0,c=0;boolean all=true;for(Member m:members.values())if(m.alive){if(m.role==Role.IMPOSTER)i++;else{c++;all&=m.done.cardinality()==15;}}if(i==0)end("§bCREW WINS","All imposters ejected");else if(i>=c)end("§cIMPOSTERS WIN","Imposters control the ship");else if(all)end("§bCREW WINS","Ship repaired");}
 void end(String a,String b){phase=Phase.END;timer=10;clearBodies();for(Player p:world.getPlayers()){p.closeInventory();title(p,a,b);p.playSound(p.getLocation(),Sound.ENTITY_PLAYER_LEVELUP,1,1);}menus.clear();puzzles.clear();}
 void clearBodies(){for(UUID id:bodies.keySet()){Entity e=Bukkit.getEntity(id);if(e!=null)e.remove();}bodies.clear();}
 void eliminate(Player p,boolean body){Member m=m(p);if(m==null||!m.alive)return;m.alive=false;mute.add(p.getUniqueId());p.closeInventory();p.getInventory().clear();if(body){ArmorStand a=world.spawn(p.getLocation(),ArmorStand.class,e->{e.setGravity(false);e.setSmall(true);e.setInvulnerable(true);e.setCustomName("§cFallen: "+p.getName());e.setCustomNameVisible(true);e.addScoreboardTag("among_body");e.getEquipment().setHelmet(new ItemStack(Material.RED_WOOL));});bodies.put(a.getUniqueId(),p.getUniqueId());}p.setGameMode(GameMode.SPECTATOR);for(Player q:world.getPlayers())if(live(q))q.hidePlayer(this,p);title(p,"§7ELIMINATED","Spectate quietly");}
 @EventHandler public void damage(EntityDamageEvent e){if(e.getEntity().getWorld()==world)e.setCancelled(true);}
 @EventHandler(priority=EventPriority.HIGHEST) public void attack(EntityDamageByEntityEvent e){if(e.getEntity().getWorld()!=world)return;e.setCancelled(true);if(phase!=Phase.PLAY||!(e.getDamager() instanceof Player p)||!(e.getEntity() instanceof Player t)||!live(p)||!live(t)||m(p).role!=Role.IMPOSTER||m(t).role==Role.IMPOSTER||p.getInventory().getItemInMainHand().getType()!=Material.IRON_SWORD||p.getLocation().distanceSquared(t.getLocation())>16||!p.hasLineOfSight(t))return;if(System.currentTimeMillis()<m(p).killAt)return;m(p).killAt=System.currentTimeMillis()+20000;eliminate(t,true);win();}
 @EventHandler public void body(PlayerInteractEntityEvent e){Player p=e.getPlayer();if(p.getWorld()!=world)return;e.setCancelled(true);if(e.getHand()!=EquipmentSlot.HAND||phase!=Phase.PLAY||!live(p))return;UUID dead=bodies.get(e.getRightClicked().getUniqueId());if(dead==null)return;Player t=p(dead);Member m=m(p),d=members.get(dead);if(m.role==Role.HEALER&&!m.healUsed&&t!=null&&t.getWorld()==world&&d!=null&&!d.alive&&!d.revived&&p.getInventory().getItemInMainHand().getType()==Material.SPLASH_POTION){m.healUsed=true;d.alive=true;d.revived=true;prepare(t);t.teleport(e.getRightClicked().getLocation());kit(t,d);mute.add(dead);for(Player q:world.getPlayers())q.showPlayer(this,t);bodies.remove(e.getRightClicked().getUniqueId());e.getRightClicked().remove();kit(p,m);title(t,"§eREVIVED","Repair, but no chat or votes");msg("A crewmate was revived.");}else meeting(p.getName()+" reported a body");}
 void meeting(String why){phase=Phase.DISCUSS;timer=40;clearBodies();sabotage=0;repairs.clear();msg(why);int i=0;for(Player p:world.getPlayers()){p.closeInventory();if(live(p)){p.teleport(at(36.5+i%8,56.5+i/8));i++;}title(p,"§eMEETING","40 seconds to discuss");}puzzles.clear();}
 void vote(){phase=Phase.VOTE;timer=20;votes.clear();menus.clear();candidates=members.entrySet().stream().filter(e->e.getValue().alive&&p(e.getKey())!=null).map(Map.Entry::getKey).toList();for(UUID id:candidates){if(members.get(id).revived)continue;Inventory inv=Bukkit.createInventory(null,27,Component.text("Vote or skip"));for(int i=0;i<candidates.size();i++){Player q=p(candidates.get(i));ItemStack h=item(Material.PLAYER_HEAD,q.getName());SkullMeta meta=(SkullMeta)h.getItemMeta();meta.setOwningPlayer(q);h.setItemMeta(meta);inv.setItem(i,h);}inv.setItem(26,item(Material.BARRIER,"Skip"));menus.put(id,inv);p(id).openInventory(inv);}}
 void resolve(){Map<UUID,Integer> counts=new HashMap<>();for(UUID id:votes.values())counts.merge(id,1,Integer::sum);int max=0;UUID winner=null;boolean tie=false;for(var e:counts.entrySet()){if(e.getValue()>max){max=e.getValue();winner=e.getKey();tie=false;}else if(e.getValue()==max)tie=true;}phase=Phase.PLAY;for(Player p:world.getPlayers())p.closeInventory();menus.clear();if(!tie&&winner!=null&&!winner.equals(new UUID(0,0))&&p(winner)!=null&&live(p(winner))){msg(p(winner).getName()+" was ejected.");eliminate(p(winner),false);}else msg("No one was ejected.");for(Member m:members.values())if(m.role==Role.IMPOSTER)m.killAt=System.currentTimeMillis()+20000;win();}
 @EventHandler public void interact(PlayerInteractEvent e){Player p=e.getPlayer();if(p.getWorld()!=world)return;e.setCancelled(true);Block b=e.getClickedBlock();if(e.getHand()!=EquipmentSlot.HAND||e.getAction()!=Action.RIGHT_CLICK_BLOCK||b==null||b.getY()!=65||phase!=Phase.PLAY||!live(p))return;Member m=m(p);int x=b.getX(),z=b.getZ();if(x==40&&z==54){if(!m.meetingUsed){m.meetingUsed=true;meeting(p.getName()+" called a meeting");}return;}if(z==56&&(x==8||x==72)){if(m.role==Role.IMPOSTER&&sabotage==0&&System.currentTimeMillis()>=sabotageReady){sabotage=45;repairs.clear();sabotageReady=System.currentTimeMillis()+90000;msg("§cReactor sabotage! Repair both red stations.");}else if(m.role!=Role.IMPOSTER&&sabotage>0){repairs.add(x);msg("Reactor repairs "+repairs.size()+"/2");if(repairs.size()==2){sabotage=0;msg("Reactor stabilized!");}}return;}if(x>=0&&x<80&&z>=0&&z<48&&x%16==8&&z%16==8){int n=z/16*5+x/16;if(!m.done.get(n))task(p,n);else bar(p,"Already completed");}}
 void task(Player p,int n){Inventory inv=Bukkit.createInventory(null,27,Component.text(TASK[n%5]));Puzzle q=new Puzzle(n,inv);puzzles.put(p.getUniqueId(),q);
  switch(q.kind){case 0,4->{while(q.targets.cardinality()<5)q.targets.set(rng.nextInt(27));for(int i=q.targets.nextSetBit(0);i>=0;i=q.targets.nextSetBit(i+1))inv.setItem(i,item(q.kind==0?Material.FIRE_CHARGE:Material.OAK_LEAVES,"Click to clear"));}
   case 1->{for(int i=10;i<=16;i++)inv.setItem(i,item(i==13?Material.LIME_STAINED_GLASS_PANE:Material.RED_STAINED_GLASS_PANE,i==13?"Align here":"Misaligned"));}
   case 2->{q.showing=true;for(int i=0;i<4;i++){q.pattern[i]=rng.nextInt(4);inv.setItem(i,item(COLOR[q.pattern[i]],"Remember "+(i+1)));}Bukkit.getScheduler().runTaskLater(this,()->{if(puzzles.get(p.getUniqueId())!=q)return;inv.clear();for(int i=0;i<4;i++)inv.setItem(10+i,item(COLOR[i],"Repeat"));q.showing=false;},60);}
   case 3->{List<Integer> colors=new ArrayList<>(List.of(0,1,2,3));Collections.shuffle(colors,rng);for(int i=0;i<4;i++){q.pattern[i]=colors.get(i);inv.setItem(i*2,item(COLOR[i],"Select wire"));inv.setItem(18+i*2,item(COLOR[q.pattern[i]],"Connect wire"));}}
  }p.openInventory(inv);
 }
 @EventHandler public void click(InventoryClickEvent e){if(!(e.getWhoClicked() instanceof Player p)||p.getWorld()!=world)return;e.setCancelled(true);UUID id=p.getUniqueId();int s=e.getRawSlot();if(phase==Phase.VOTE&&menus.get(id)==e.getView().getTopInventory()&&!votes.containsKey(id)&&live(p)&&!m(p).revived){if(s==26||s>=0&&s<candidates.size()){votes.put(id,s==26?new UUID(0,0):candidates.get(s));Bukkit.getScheduler().runTask(this,()->p.closeInventory());}return;}Puzzle q=puzzles.get(id);if(phase!=Phase.PLAY||q==null||q.inv!=e.getView().getTopInventory()||!live(p)||s<0||s>=27)return;boolean done=false;
  switch(q.kind){case 0,4->{if(q.targets.get(s)){q.targets.clear(s);q.inv.setItem(s,null);done=q.targets.isEmpty();}}case 1->done=s==13;case 2->{if(!q.showing&&s>=10&&s<=13&&q.progress<4){if(s-10==q.pattern[q.progress])done=++q.progress==4;else{q.progress=0;bar(p,"Try again");}}}case 3->{if(s<=6&&s%2==0&&q.inv.getItem(s)!=null)q.selected=s/2;else if(s>=18&&s<=24&&s%2==0&&q.selected>=0&&q.inv.getItem(s)!=null){if(q.pattern[(s-18)/2]==q.selected){q.inv.setItem(q.selected*2,null);q.inv.setItem(s,null);done=++q.progress==4;}q.selected=-1;}}}
  if(done){m(p).done.set(q.station);puzzles.remove(id);Bukkit.getScheduler().runTask(this,()->{p.closeInventory();win();});p.playSound(p.getLocation(),Sound.ENTITY_EXPERIENCE_ORB_PICKUP,1,1);bar(p,"Task complete "+m(p).done.cardinality()+"/15");}
 }
 @EventHandler public void drag(InventoryDragEvent e){if(e.getWhoClicked().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void close(InventoryCloseEvent e){UUID id=e.getPlayer().getUniqueId();Puzzle q=puzzles.get(id);if(q!=null&&q.inv==e.getInventory())puzzles.remove(id);}
 @EventHandler public void drop(PlayerDropItemEvent e){if(e.getPlayer().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void pickup(EntityPickupItemEvent e){if(e.getEntity().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void place(BlockPlaceEvent e){if(e.getBlock().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void breakBlock(BlockBreakEvent e){if(e.getBlock().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void food(FoodLevelChangeEvent e){if(e.getEntity().getWorld()==world)e.setCancelled(true);}
 @EventHandler public void chat(AsyncChatEvent e){if(mute.contains(e.getPlayer().getUniqueId()))e.setCancelled(true);}
 @EventHandler public void commands(PlayerCommandPreprocessEvent e){if(e.getPlayer().getWorld()==world&&!e.getMessage().toLowerCase(Locale.ROOT).matches("/(amongeveryone:)?among( .*)?"))e.setCancelled(true);}
}