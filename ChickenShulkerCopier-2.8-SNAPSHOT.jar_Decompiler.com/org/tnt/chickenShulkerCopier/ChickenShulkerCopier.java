package org.tnt.chickenShulkerCopier;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent.Builder;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.BlockState;
import org.bukkit.block.ShulkerBox;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ChickenShulkerCopier extends JavaPlugin implements Listener, TabExecutor {
   private long stage1Duration = 3600L;
   private long stage1Interval = 120L;
   private long stage2Duration = 3600L;
   private long stage2Interval = 300L;
   private long stage3Interval = 600L;
   private int maxChickensPerPlayer = 4;
   private int maxBoxes = 174;
   private long maxLifetime = 86400L;
   private File dataFile;
   private File banFile;
   private YamlConfiguration dataConfig;
   private YamlConfiguration banConfig;
   private final Map<UUID, ChickenShulkerCopier.BoundChicken> boundChickens = new HashMap();
   private final Map<UUID, LinkedList<UUID>> playerChickenMap = new HashMap();
   private final Set<String> bannedItemFingerprints = new HashSet();

   public void onEnable() {
      this.saveDefaultConfig();
      this.loadConfig();
      this.loadData();
      this.loadBanList();
      Bukkit.getPluginManager().registerEvents(this, this);
      ((PluginCommand)Objects.requireNonNull(this.getCommand("csc"))).setExecutor(this);
      ((PluginCommand)Objects.requireNonNull(this.getCommand("csc"))).setTabCompleter(this);
      (new ChickenShulkerCopier.ChickenEggTask()).runTaskTimer(this, 20L, 20L);
      this.getLogger().info("ChickenShulkerCopier 复制坤插件 启动成功！");
   }

   public void onDisable() {
      this.saveData();
      this.saveBanList();
      this.getLogger().info("ChickenShulkerCopier 复制坤插件已关闭，数据已保存。");
   }

   private void loadConfig() {
      FileConfiguration config = this.getConfig();
      this.stage1Duration = config.getLong("stage1_duration", 3600L);
      this.stage1Interval = config.getLong("stage1_interval", 120L);
      this.stage2Duration = config.getLong("stage2_duration", 3600L);
      this.stage2Interval = config.getLong("stage2_interval", 300L);
      this.stage3Interval = config.getLong("stage3_interval", 600L);
      this.maxChickensPerPlayer = config.getInt("max_chickens_per_player", 4);
      this.maxBoxes = config.getInt("max_boxes", 174);
      this.maxLifetime = config.getLong("max_lifetime", 86400L);
   }

   private void loadData() {
      this.dataFile = new File(this.getDataFolder(), "bound_chickens.yml");
      if (!this.dataFile.exists()) {
         this.dataConfig = new YamlConfiguration();
      } else {
         this.dataConfig = YamlConfiguration.loadConfiguration(this.dataFile);
         this.boundChickens.clear();
         this.playerChickenMap.clear();
         Iterator var1 = this.dataConfig.getKeys(false).iterator();

         while(var1.hasNext()) {
            String chickenId = (String)var1.next();
            UUID chickenUUID = UUID.fromString(chickenId);
            UUID owner = UUID.fromString((String)Objects.requireNonNull(this.dataConfig.getString(chickenId + ".owner")));
            long bindTime = this.dataConfig.getLong(chickenId + ".bindTime");
            long nextTime = this.dataConfig.getLong(chickenId + ".nextTime");
            int boxes = this.dataConfig.getInt(chickenId + ".boxes");
            ItemStack shulker = this.dataConfig.getItemStack(chickenId + ".shulker");
            String shulkerName = this.dataConfig.getString(chickenId + ".shulkerName", "潜影盒");
            ChickenShulkerCopier.BoundChicken bc = new ChickenShulkerCopier.BoundChicken(chickenUUID, owner, shulker, bindTime, nextTime, boxes, shulkerName);
            this.boundChickens.put(chickenUUID, bc);
            ((LinkedList)this.playerChickenMap.computeIfAbsent(owner, (k) -> {
               return new LinkedList();
            })).add(chickenUUID);
         }

      }
   }

   private void saveData() {
      if (this.dataConfig == null) {
         this.dataConfig = new YamlConfiguration();
      }

      Iterator var1 = (new HashSet(this.dataConfig.getKeys(false))).iterator();

      while(var1.hasNext()) {
         String key = (String)var1.next();
         this.dataConfig.set(key, (Object)null);
      }

      var1 = this.boundChickens.values().iterator();

      while(var1.hasNext()) {
         ChickenShulkerCopier.BoundChicken bc = (ChickenShulkerCopier.BoundChicken)var1.next();
         String path = bc.chickenUUID.toString();
         this.dataConfig.set(path + ".owner", bc.ownerUUID.toString());
         this.dataConfig.set(path + ".bindTime", bc.bindTime);
         this.dataConfig.set(path + ".nextTime", bc.nextEggTime);
         this.dataConfig.set(path + ".boxes", bc.boxesLaid);
         this.dataConfig.set(path + ".shulker", bc.shulkerBox);
         this.dataConfig.set(path + ".shulkerName", bc.shulkerBoxName);
      }

      try {
         this.dataConfig.save(this.dataFile);
      } catch (IOException var4) {
         this.getLogger().warning("保存数据文件失败: " + var4.getMessage());
      }

   }

   private void loadBanList() {
      this.banFile = new File(this.getDataFolder(), "banned_items.yml");
      if (!this.banFile.exists()) {
         try {
            if (!this.getDataFolder().exists() && !this.getDataFolder().mkdirs()) {
               this.getLogger().warning("无法创建插件目录");
               return;
            }

            if (!this.banFile.createNewFile()) {
               this.getLogger().warning("无法创建黑名单文件");
               return;
            }
         } catch (IOException var2) {
            this.getLogger().warning("无法创建黑名单文件: " + var2.getMessage());
         }

         this.banConfig = new YamlConfiguration();
      } else {
         this.banConfig = YamlConfiguration.loadConfiguration(this.banFile);
         this.bannedItemFingerprints.clear();
         if (this.banConfig.contains("banned-items")) {
            List<String> fingerprints = this.banConfig.getStringList("banned-items");
            this.bannedItemFingerprints.addAll(fingerprints);
         }

      }
   }

   private void saveBanList() {
      if (this.banConfig == null) {
         this.banConfig = new YamlConfiguration();
      }

      this.banConfig.set("banned-items", new ArrayList(this.bannedItemFingerprints));

      try {
         this.banConfig.save(this.banFile);
      } catch (IOException var2) {
         this.getLogger().warning("保存黑名单失败: " + var2.getMessage());
      }

   }

   @EventHandler
   public void onPlayerFeedChicken(PlayerInteractEntityEvent event) {
      Entity var3 = event.getRightClicked();
      if (var3 instanceof Chicken) {
         Chicken chicken = (Chicken)var3;
         Player player = event.getPlayer();
         if (player.hasPermission("chickenshulker.use")) {
            if (event.getHand() == EquipmentSlot.HAND) {
               ItemStack item = player.getInventory().getItemInMainHand();
               if (this.isShulkerBox(item)) {
                  if (!chicken.isAdult()) {
                     player.sendMessage(Component.text("未满18 禁!", NamedTextColor.RED));
                     event.setCancelled(true);
                  } else {
                     List<String> bannedInShulker = this.checkBannedItems(item);
                     if (!bannedInShulker.isEmpty()) {
                        event.setCancelled(true);
                        player.sendMessage(Component.text("请移除以下不可复制物品!", NamedTextColor.RED));
                        player.sendMessage(Component.text("包含以下禁止物品:", NamedTextColor.YELLOW));
                        bannedInShulker.forEach((name) -> {
                           player.sendMessage(Component.text("- " + name, NamedTextColor.GRAY));
                        });
                     } else {
                        UUID chickenId = chicken.getUniqueId();
                        UUID playerId = player.getUniqueId();
                        LinkedList<UUID> chickens = (LinkedList)this.playerChickenMap.computeIfAbsent(playerId, (k) -> {
                           return new LinkedList();
                        });
                        boolean alreadyBound = this.boundChickens.containsKey(chickenId);
                        long now = System.currentTimeMillis() / 1000L;
                        if (alreadyBound) {
                           ChickenShulkerCopier.BoundChicken bc = (ChickenShulkerCopier.BoundChicken)this.boundChickens.get(chickenId);
                           if (!bc.ownerUUID.equals(playerId)) {
                              player.sendMessage(Component.text("名坤有主了!", NamedTextColor.RED));
                              return;
                           }

                           bc.shulkerBox = item.clone();
                           bc.bindTime = now;
                           bc.nextEggTime = now + this.getCurrentInterval(0L);
                           bc.boxesLaid = 0;
                           bc.shulkerBoxName = this.getShulkerName(item);
                           this.updateChickenName(chicken, bc, now);
                           player.sendMessage(Component.text("坤坤可以下新的盒子了~", NamedTextColor.GREEN));
                        } else {
                           if (chickens.size() >= this.maxChickensPerPlayer) {
                              UUID oldest = (UUID)chickens.poll();
                              if (oldest != null) {
                                 this.boundChickens.remove(oldest);
                                 player.sendMessage(Component.text("超出最大拥有坤，最早的坤解绑", NamedTextColor.YELLOW));
                              }
                           }

                           String shulkerName = this.getShulkerName(item);
                           ChickenShulkerCopier.BoundChicken bc = new ChickenShulkerCopier.BoundChicken(chickenId, playerId, item.clone(), now, now + this.getCurrentInterval(0L), 0, shulkerName);
                           this.boundChickens.put(chickenId, bc);
                           chickens.add(chickenId);
                           this.updateChickenName(chicken, bc, now);
                           player.sendMessage(Component.text("恭喜!你拥有了一只复制坤!", NamedTextColor.GREEN));
                        }

                        this.saveData();
                     }
                  }
               }
            }
         }
      }
   }

   private void updateChickenName(Chicken chicken, ChickenShulkerCopier.BoundChicken bc, long currentTime) {
      long remaining = bc.nextEggTime - currentTime;
      if (remaining < 0L) {
         remaining = 0L;
      }

      int minutes = (int)(remaining / 60L);
      int seconds = (int)(remaining % 60L);
      String timeStr = String.format("%d分%02d秒", minutes, seconds);
      Component name = ((Builder)((Builder)((Builder)Component.text().append(Component.text("复制鸡:", TextColor.color(5635925), new TextDecoration[]{TextDecoration.BOLD}))).append(Component.text(bc.shulkerBoxName, TextColor.color(5636095)))).append(Component.text("「" + timeStr + "」", TextColor.color(16777045), new TextDecoration[]{TextDecoration.BOLD}))).build();
      chicken.customName(name);
      chicken.setCustomNameVisible(true);
   }

   private String getShulkerName(ItemStack shulker) {
      if (shulker.hasItemMeta()) {
         ItemMeta meta = shulker.getItemMeta();
         if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            return LegacyComponentSerializer.legacySection().serialize((Component)Objects.requireNonNull(meta.displayName()));
         }
      }

      String typeName = shulker.getType().name();
      return "SHULKER_BOX".equals(typeName) ? "SHULKER BOX" : typeName.replace("_SHULKER_BOX", "").replace("_", " ");
   }

   private List<String> checkBannedItems(ItemStack shulker) {
      if (!shulker.hasItemMeta()) {
         return Collections.emptyList();
      } else {
         ItemMeta meta = shulker.getItemMeta();
         if (meta instanceof BlockStateMeta) {
            BlockStateMeta bsm = (BlockStateMeta)meta;
            BlockState var5 = bsm.getBlockState();
            if (var5 instanceof ShulkerBox) {
               ShulkerBox box = (ShulkerBox)var5;
               Inventory inv = box.getInventory();
               ArrayList bannedFound = new ArrayList();
               ItemStack[] var7 = inv.getContents();
               int var8 = var7.length;

               for(int var9 = 0; var9 < var8; ++var9) {
                  ItemStack item = var7[var9];
                  if (item != null && !item.getType().isAir() && this.isItemBanned(item)) {
                     bannedFound.add(this.getItemName(item));
                  }
               }

               return bannedFound;
            } else {
               return Collections.emptyList();
            }
         } else {
            return Collections.emptyList();
         }
      }
   }

   private boolean isItemBanned(ItemStack item) {
      if (item != null && item.getType() != Material.AIR) {
         String fingerprint = this.generateItemFingerprint(item);
         return this.bannedItemFingerprints.contains(fingerprint);
      } else {
         return false;
      }
   }

   private String generateItemFingerprint(ItemStack item) {
      StringBuilder fingerprint = new StringBuilder(item.getType().name());
      if (item.hasItemMeta()) {
         ItemMeta meta = item.getItemMeta();
         String var10001;
         if (meta.hasEnchants()) {
            List<String> enchants = new ArrayList();
            Iterator var5 = meta.getEnchants().entrySet().iterator();

            while(var5.hasNext()) {
               Entry<Enchantment, Integer> entry = (Entry)var5.next();
               var10001 = ((Enchantment)entry.getKey()).getKey().getKey();
               enchants.add(var10001 + ":" + String.valueOf(entry.getValue()));
            }

            Collections.sort(enchants);
            var5 = enchants.iterator();

            while(var5.hasNext()) {
               String enchant = (String)var5.next();
               fingerprint.append(";").append(enchant);
            }
         }

         if (meta.hasCustomModelData()) {
            fingerprint.append(";model:").append(meta.getCustomModelData());
         }

         if (meta instanceof PotionMeta) {
            PotionMeta potionMeta = (PotionMeta)meta;
            if (!potionMeta.getCustomEffects().isEmpty()) {
               List<String> effects = new ArrayList();
               Iterator var12 = potionMeta.getCustomEffects().iterator();

               while(var12.hasNext()) {
                  PotionEffect effect = (PotionEffect)var12.next();
                  var10001 = effect.getType().getKey().getKey();
                  effects.add(var10001 + ":" + effect.getAmplifier() + ":" + effect.getDuration());
               }

               Collections.sort(effects);
               var12 = effects.iterator();

               while(var12.hasNext()) {
                  String effect = (String)var12.next();
                  fingerprint.append(";effect:").append(effect);
               }
            }
         }

         if (meta instanceof SkullMeta) {
            SkullMeta skullMeta = (SkullMeta)meta;
            if (skullMeta.hasOwner()) {
               fingerprint.append(";skull:").append(skullMeta.getOwningPlayer() != null ? skullMeta.getOwningPlayer().getUniqueId() : "unknown");
            }
         }
      }

      return fingerprint.toString();
   }

   private String getItemName(ItemStack item) {
      if (item == null) {
         return "未知物品";
      } else {
         if (item.hasItemMeta()) {
            ItemMeta meta = item.getItemMeta();
            if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
               return LegacyComponentSerializer.legacySection().serialize((Component)Objects.requireNonNull(meta.displayName()));
            }
         }

         return item.getType().name().toLowerCase().replace("_", " ");
      }
   }

   @EventHandler
   public void onChickenDropEgg(EntityDropItemEvent event) {
      if (event.getEntityType() == EntityType.CHICKEN) {
         if (this.boundChickens.containsKey(event.getEntity().getUniqueId()) && event.getItemDrop().getItemStack().getType() == Material.EGG) {
            event.setCancelled(true);
            Location loc = event.getEntity().getLocation();
            event.getEntity().getWorld().playSound(loc, Sound.BLOCK_WOOL_PLACE, 0.01F, 1.0F);
         }

      }
   }

   @EventHandler
   public void onChickenDeath(EntityDeathEvent event) {
      if (event.getEntity() instanceof Chicken) {
         Chicken chicken = (Chicken)event.getEntity();
         UUID chickenId = chicken.getUniqueId();
         if (this.boundChickens.containsKey(chickenId)) {
            ChickenShulkerCopier.BoundChicken bc = (ChickenShulkerCopier.BoundChicken)this.boundChickens.get(chickenId);
            event.getDrops().clear();
            event.setDroppedExp(0);
            Location loc = chicken.getLocation();
            chicken.getWorld().playSound(loc, Sound.ENTITY_GENERIC_EXPLODE, 1.0F, 1.0F);
            this.boundChickens.remove(chickenId);
            LinkedList<UUID> chickens = (LinkedList)this.playerChickenMap.get(bc.ownerUUID);
            if (chickens != null) {
               chickens.remove(chickenId);
            }

            this.saveData();
         }

      }
   }

   private boolean isShulkerBox(ItemStack item) {
      if (item == null) {
         return false;
      } else {
         Material type = item.getType();
         String typeName = type.name();
         return "SHULKER_BOX".equals(typeName) || typeName.endsWith("_SHULKER_BOX");
      }
   }

   private long getCurrentInterval(long elapsed) {
      if (elapsed < this.stage1Duration) {
         return this.stage1Interval;
      } else {
         return elapsed < this.stage1Duration + this.stage2Duration ? this.stage2Interval : this.stage3Interval;
      }
   }

   public boolean onCommand(@NotNull CommandSender sender, Command cmd, @NotNull String label, String[] args) {
      if (!cmd.getName().equalsIgnoreCase("csc")) {
         return false;
      } else if (args.length == 0) {
         this.showHelp(sender);
         return true;
      } else {
         String var5 = args[0].toLowerCase();
         byte var6 = -1;
         switch(var5.hashCode()) {
         case -934641255:
            if (var5.equals("reload")) {
               var6 = 4;
            }
            break;
         case -934610812:
            if (var5.equals("remove")) {
               var6 = 2;
            }
            break;
         case 96417:
            if (var5.equals("add")) {
               var6 = 1;
            }
            break;
         case 3237038:
            if (var5.equals("info")) {
               var6 = 0;
            }
            break;
         case 3322014:
            if (var5.equals("list")) {
               var6 = 3;
            }
         }

         Player player;
         switch(var6) {
         case 0:
            this.showInfo(sender);
            break;
         case 1:
            if (!(sender instanceof Player)) {
               sender.sendMessage(Component.text("只有玩家可以使用此命令!", NamedTextColor.RED));
               return true;
            }

            player = (Player)sender;
            this.addBannedItem(player);
            break;
         case 2:
            if (!(sender instanceof Player)) {
               sender.sendMessage(Component.text("只有玩家可以使用此命令!", NamedTextColor.RED));
               return true;
            }

            player = (Player)sender;
            this.removeBannedItem(player);
            break;
         case 3:
            if (!(sender instanceof Player)) {
               sender.sendMessage(Component.text("只有玩家可以使用此命令!", NamedTextColor.RED));
               return true;
            }

            player = (Player)sender;
            this.listBannedItems(player);
            break;
         case 4:
            if (!sender.hasPermission("chickenshulker.admin")) {
               sender.sendMessage(Component.text("你没有权限使用此命令!", NamedTextColor.RED));
               return true;
            }

            if (sender instanceof Player) {
               player = (Player)sender;
               this.reloadPlugin(player);
            } else {
               this.reloadPlugin(sender);
            }
            break;
         default:
            this.showHelp(sender);
         }

         return true;
      }
   }

   private void showHelp(CommandSender sender) {
      sender.sendMessage(Component.text("===== 复制鸡插件命令帮助 =====", NamedTextColor.GOLD));
      sender.sendMessage(Component.text("/csc help - 显示此帮助信息", NamedTextColor.YELLOW));
      sender.sendMessage(Component.text("/csc info - 显示插件信息", NamedTextColor.YELLOW));
      if (sender.hasPermission("chickenshulker.admin")) {
         sender.sendMessage(Component.text("/csc add - 添加手持物品到黑名单", NamedTextColor.YELLOW));
         sender.sendMessage(Component.text("/csc remove - 移除手持物品从黑名单", NamedTextColor.YELLOW));
         sender.sendMessage(Component.text("/csc list - 列出所有黑名单物品", NamedTextColor.YELLOW));
         sender.sendMessage(Component.text("/csc reload - 重载插件配置", NamedTextColor.YELLOW));
      }

      sender.sendMessage(Component.text("提示: 手持潜影盒右键鸡即可绑定复制鸡", NamedTextColor.GREEN));
      sender.sendMessage(Component.text("注意: 幼年鸡不能被绑定!", NamedTextColor.RED));
   }

   private void showInfo(CommandSender sender) {
      sender.sendMessage(Component.text("ChickenShulkerCopier v2.8 by Scriptirc", NamedTextColor.YELLOW));
      sender.sendMessage(Component.text("配置文件：plugins/ChickenShulkerCopier/config.yml", NamedTextColor.GRAY));
      sender.sendMessage(Component.text("数据文件：plugins/ChickenShulkerCopier/bound_chickens.yml", NamedTextColor.GRAY));
      sender.sendMessage(Component.text("黑名单文件：plugins/ChickenShulkerCopier/banned_items.yml", NamedTextColor.GRAY));
   }

   private void addBannedItem(Player player) {
      if (!player.hasPermission("chickenshulker.admin")) {
         player.sendMessage(Component.text("你没有权限使用此命令!", NamedTextColor.RED));
      } else {
         ItemStack hand = player.getInventory().getItemInMainHand();
         if (hand.getType().isAir()) {
            player.sendMessage(Component.text("请手持要添加的物品!", NamedTextColor.RED));
         } else {
            String fingerprint = this.generateItemFingerprint(hand);
            if (this.bannedItemFingerprints.contains(fingerprint)) {
               player.sendMessage(Component.text("该物品已在黑名单中!", NamedTextColor.YELLOW));
            } else {
               this.bannedItemFingerprints.add(fingerprint);
               this.saveBanList();
               player.sendMessage(Component.text("已添加物品到黑名单: " + this.getItemName(hand), NamedTextColor.GREEN));
               player.sendMessage(Component.text("物品指纹: " + fingerprint, NamedTextColor.GRAY));
            }
         }
      }
   }

   private void removeBannedItem(Player player) {
      if (!player.hasPermission("chickenshulker.admin")) {
         player.sendMessage(Component.text("你没有权限使用此命令!", NamedTextColor.RED));
      } else {
         ItemStack hand = player.getInventory().getItemInMainHand();
         if (hand.getType().isAir()) {
            player.sendMessage(Component.text("请手持要移除的物品!", NamedTextColor.RED));
         } else {
            String fingerprint = this.generateItemFingerprint(hand);
            if (!this.bannedItemFingerprints.contains(fingerprint)) {
               player.sendMessage(Component.text("该物品不在黑名单中!", NamedTextColor.YELLOW));
            } else {
               this.bannedItemFingerprints.remove(fingerprint);
               this.saveBanList();
               player.sendMessage(Component.text("已从黑名单中移除: " + this.getItemName(hand), NamedTextColor.GREEN));
            }
         }
      }
   }

   private void listBannedItems(Player player) {
      if (!player.hasPermission("chickenshulker.admin")) {
         player.sendMessage(Component.text("你没有权限使用此命令!", NamedTextColor.RED));
      } else if (this.bannedItemFingerprints.isEmpty()) {
         player.sendMessage(Component.text("黑名单为空", NamedTextColor.GREEN));
      } else {
         player.sendMessage(Component.text("===== 黑名单物品 =====", NamedTextColor.GOLD));
         player.sendMessage(Component.text("总计: " + this.bannedItemFingerprints.size() + " 个物品", NamedTextColor.YELLOW));
         List<String> sortedFingerprints = new ArrayList(this.bannedItemFingerprints);
         Collections.sort(sortedFingerprints);
         int index = 1;
         Iterator var4 = sortedFingerprints.iterator();

         while(var4.hasNext()) {
            String fingerprint = (String)var4.next();
            String materialName = fingerprint.contains(";") ? fingerprint.substring(0, fingerprint.indexOf(";")) : fingerprint;

            int var10001;
            try {
               Material material = Material.valueOf(materialName);
               var10001 = index++;
               player.sendMessage(Component.text(var10001 + ". " + material.name().toLowerCase().replace("_", " "), NamedTextColor.GRAY));
               player.sendMessage(Component.text("  指纹: " + fingerprint, NamedTextColor.DARK_GRAY));
            } catch (IllegalArgumentException var8) {
               var10001 = index++;
               player.sendMessage(Component.text(var10001 + ". 未知物品类型: " + materialName, NamedTextColor.GRAY));
               player.sendMessage(Component.text("  指纹: " + fingerprint, NamedTextColor.DARK_GRAY));
            }
         }

      }
   }

   private void reloadPlugin(Player player) {
      this.reloadConfig();
      this.loadConfig();
      this.loadBanList();
      player.sendMessage(Component.text("插件已重载!", NamedTextColor.GREEN));
      player.sendMessage(Component.text("配置已重新加载", NamedTextColor.GREEN));
      player.sendMessage(Component.text("黑名单已重载 (" + this.bannedItemFingerprints.size() + " 个物品)", NamedTextColor.GREEN));
   }

   private void reloadPlugin(CommandSender sender) {
      this.reloadConfig();
      this.loadConfig();
      this.loadBanList();
      sender.sendMessage(Component.text("[复制鸡] 插件已重载!", NamedTextColor.GREEN));
      sender.sendMessage(Component.text("[复制鸡] 配置已重新加载", NamedTextColor.GREEN));
      sender.sendMessage(Component.text("[复制鸡] 黑名单已重载 (" + this.bannedItemFingerprints.size() + " 个物品)", NamedTextColor.GREEN));
   }

   @Nullable
   public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command cmd, @NotNull String alias, @NotNull String[] args) {
      if (!cmd.getName().equalsIgnoreCase("csc")) {
         return null;
      } else if (args.length == 1) {
         List<String> commands = new ArrayList(Arrays.asList("help", "info", "add", "remove", "list", "reload"));
         if (!sender.hasPermission("chickenshulker.admin")) {
            commands.remove("add");
            commands.remove("remove");
            commands.remove("list");
            commands.remove("reload");
         }

         return commands;
      } else {
         return null;
      }
   }

   private class ChickenEggTask extends BukkitRunnable {
      public void run() {
         long now = System.currentTimeMillis() / 1000L;
         Iterator it = ChickenShulkerCopier.this.boundChickens.entrySet().iterator();

         while(true) {
            while(true) {
               while(it.hasNext()) {
                  Entry<UUID, ChickenShulkerCopier.BoundChicken> entry = (Entry)it.next();
                  ChickenShulkerCopier.BoundChicken bc = (ChickenShulkerCopier.BoundChicken)entry.getValue();
                  Entity e = Bukkit.getEntity(bc.chickenUUID);
                  if (e instanceof Chicken) {
                     Chicken chicken = (Chicken)e;
                     if (!e.isDead()) {
                        long elapsed = now - bc.bindTime;
                        ChickenShulkerCopier.this.updateChickenName(chicken, bc, now);
                        if (bc.boxesLaid < ChickenShulkerCopier.this.maxBoxes && elapsed < ChickenShulkerCopier.this.maxLifetime) {
                           if (now >= bc.nextEggTime) {
                              Location loc = e.getLocation();
                              e.getWorld().playSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 1.0F, 1.0F);
                              e.getWorld().dropItemNaturally(e.getLocation(), bc.shulkerBox.clone());
                              ++bc.boxesLaid;
                              long nextInterval = ChickenShulkerCopier.this.getCurrentInterval(elapsed);
                              bc.nextEggTime = now + nextInterval;
                              ChickenShulkerCopier.this.updateChickenName(chicken, bc, now);
                           }
                           continue;
                        }

                        chicken.damage(1000.0D);
                        continue;
                     }
                  }

                  LinkedList<UUID> chickens = (LinkedList)ChickenShulkerCopier.this.playerChickenMap.get(bc.ownerUUID);
                  if (chickens != null) {
                     chickens.remove(bc.chickenUUID);
                  }

                  it.remove();
               }

               ChickenShulkerCopier.this.saveData();
               return;
            }
         }
      }
   }

   private static class BoundChicken {
      final UUID chickenUUID;
      final UUID ownerUUID;
      ItemStack shulkerBox;
      String shulkerBoxName;
      long bindTime;
      long nextEggTime;
      int boxesLaid;

      BoundChicken(UUID chickenUUID, UUID ownerUUID, ItemStack shulkerBox, long bindTime, long nextEggTime, int boxesLaid, String shulkerBoxName) {
         this.chickenUUID = chickenUUID;
         this.ownerUUID = ownerUUID;
         this.shulkerBox = shulkerBox;
         this.bindTime = bindTime;
         this.nextEggTime = nextEggTime;
         this.boxesLaid = boxesLaid;
         this.shulkerBoxName = shulkerBoxName;
      }
   }
}
