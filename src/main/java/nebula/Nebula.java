package nebula;

import java.io.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.tileentity.*;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.client.event.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.lwjgl.input.Keyboard;

@Mod(modid = "nebula", name = "Nebula", version = "1.0", clientSideOnly = true)
public class Nebula {
    static final Minecraft mc = Minecraft.getMinecraft();
    static final String[][] CATS = {
        {"Movement", "Flight", "Speed", "NoFall", "AutoSprint"},
        {"Combat", "MobAura"},
        {"Render", "MobESP", "ChestESP", "Fullbright", "Zoom", "Crosshair"},
        {"HUD", "ActiveList", "Info", "Armor", "Effects", "Keystrokes"}};
    static final Set<String> CHEATS = new HashSet<>(Arrays.asList("Flight", "Speed", "NoFall", "MobAura", "MobESP", "ChestESP"));
    static final Set<String> on = new LinkedHashSet<>(), live = new HashSet<>();
    static final Map<String, Integer> binds = new HashMap<>();
    static final Properties cfg = new Properties();
    static final File file = new File(mc.gameDir, "config/nebula.properties");
    static float oldGamma, oldFov;

    @Mod.EventHandler
    public void init(FMLInitializationEvent e) {
        try (InputStream in = new FileInputStream(file)) { cfg.load(in); } catch (IOException ignored) {}
        for (String[] c : CATS) for (int i = 1; i < c.length; i++) {
            if ("true".equals(cfg.getProperty(c[i]))) on.add(c[i]);
            binds.put(c[i], Integer.parseInt(cfg.getProperty("key." + c[i], "0")));
        }
        MinecraftForge.EVENT_BUS.register(this);
    }

    static void save() {
        for (String[] c : CATS) for (int i = 1; i < c.length; i++) {
            cfg.setProperty(c[i], "" + on.contains(c[i]));
            cfg.setProperty("key." + c[i], "" + binds.get(c[i]));
        }
        try (OutputStream out = new FileOutputStream(file)) { cfg.store(out, "Nebula"); } catch (IOException ignored) {}
    }

    static void toggle(String m) { if (!on.remove(m)) on.add(m); save(); }

    /* читерские модули работают только в закрытом одиночном мире */
    static boolean solo() {
        IntegratedServer s = mc.getIntegratedServer();
        return mc.isSingleplayer() && s != null && !s.getPublic();
    }

    static void start(String m) {
        if (m.equals("Fullbright")) { oldGamma = mc.gameSettings.gammaSetting; mc.gameSettings.gammaSetting = 100; }
        if (m.equals("Zoom")) { oldFov = mc.gameSettings.fovSetting; mc.gameSettings.fovSetting = 30; }
    }

    static void stop(String m) {
        if (m.equals("Fullbright")) mc.gameSettings.gammaSetting = oldGamma;
        if (m.equals("Zoom")) mc.gameSettings.fovSetting = oldFov;
        if (mc.player == null) return;
        if (m.equals("Flight")) {
            mc.player.capabilities.allowFlying = mc.player.isCreative() || mc.player.isSpectator();
            if (!mc.player.capabilities.allowFlying) mc.player.capabilities.isFlying = false;
        }
        if (m.equals("Speed")) mc.player.capabilities.setPlayerWalkSpeed(0.1F);
        if (m.equals("MobESP")) for (Entity en : mc.world.loadedEntityList) if (en instanceof IMob) en.setGlowing(false);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || mc.player == null || mc.world == null) return;
        for (String[] c : CATS) for (int i = 1; i < c.length; i++) {
            String m = c[i];
            boolean want = on.contains(m) && (!CHEATS.contains(m) || solo());
            if (want && live.add(m)) start(m);
            if (!want && live.remove(m)) stop(m);
        }
        if (live.contains("Flight")) mc.player.capabilities.allowFlying = true;
        if (live.contains("Speed")) mc.player.capabilities.setPlayerWalkSpeed(0.25F);
        if (live.contains("AutoSprint") && mc.player.moveForward > 0 && !mc.player.collidedHorizontally) mc.player.setSprinting(true);
        if (live.contains("NoFall")) {
            final IntegratedServer s = mc.getIntegratedServer();
            final UUID id = mc.player.getUniqueID();
            s.addScheduledTask(() -> { EntityPlayerMP p = s.getPlayerList().getPlayerByUUID(id); if (p != null) p.fallDistance = 0; });
        }
        for (Entity en : mc.world.loadedEntityList) {
            if (!(en instanceof IMob) || en.isDead) continue;
            if (live.contains("MobESP")) en.setGlowing(true);
            if (live.contains("MobAura") && mc.currentScreen == null && mc.player.getDistance(en) < 4
                    && mc.player.canEntityBeSeen(en) && mc.player.getCooledAttackStrength(0) >= 1) {
                mc.playerController.attackEntity(mc.player, en);
                mc.player.swingArm(EnumHand.MAIN_HAND);
            }
        }
    }

    @SubscribeEvent
    public void key(InputEvent.KeyInputEvent e) {
        int k = Keyboard.getEventKey();
        if (!Keyboard.getEventKeyState() || k == 0 || mc.currentScreen != null) return;
        if (k == Keyboard.KEY_RSHIFT) mc.displayGuiScreen(new ClickGui());
        else for (Map.Entry<String, Integer> b : binds.entrySet()) if (b.getValue() == k) toggle(b.getKey());
    }

    static void text(String s, int x, int y, int color) { mc.fontRenderer.drawStringWithShadow(s, x, y, color); }

    @SubscribeEvent
    public void hud(RenderGameOverlayEvent.Post e) {
        if (e.getType() != RenderGameOverlayEvent.ElementType.ALL || mc.currentScreen instanceof ClickGui) return;
        ScaledResolution r = new ScaledResolution(mc);
        int w = r.getScaledWidth(), h = r.getScaledHeight(), y = 4;
        if (on.contains("Info")) {
            text("Nebula 1.0 | " + Minecraft.getDebugFPS() + " FPS", 4, y, 0x55CCFF);
            text(String.format("XYZ %.1f %.1f %.1f", mc.player.posX, mc.player.posY, mc.player.posZ), 4, y += 10, -1);
            text(new java.text.SimpleDateFormat("HH:mm").format(new Date()), 4, y += 10, -1);
            y += 12;
        }
        if (on.contains("Effects")) for (PotionEffect p : mc.player.getActivePotionEffects()) {
            text(net.minecraft.client.resources.I18n.format(p.getEffectName()) + " " + p.getDuration() / 20 + "s", 4, y, 0xFF88FF);
            y += 10;
        }
        if (on.contains("ActiveList")) {
            int ly = 4;
            for (String m : live) { text(m, w - mc.fontRenderer.getStringWidth(m) - 4, ly, 0x55FF88); ly += 10; }
        }
        if (on.contains("Armor")) {
            int ay = h / 2 - 32;
            for (EntityEquipmentSlot s : new EntityEquipmentSlot[]{EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST, EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET}) {
                ItemStack it = mc.player.getItemStackFromSlot(s);
                if (!it.isEmpty()) {
                    net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
                    mc.getRenderItem().renderItemAndEffectIntoGUI(it, w - 20, ay);
                    mc.getRenderItem().renderItemOverlays(mc.fontRenderer, it, w - 20, ay);
                    net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
                }
                ay += 16;
            }
        }
        if (on.contains("Keystrokes")) {
            key("W", 26, h - 68, mc.gameSettings.keyBindForward.isKeyDown());
            key("A", 4, h - 46, mc.gameSettings.keyBindLeft.isKeyDown());
            key("S", 26, h - 46, mc.gameSettings.keyBindBack.isKeyDown());
            key("D", 48, h - 46, mc.gameSettings.keyBindRight.isKeyDown());
        }
        if (on.contains("Crosshair")) {
            Gui.drawRect(w / 2 - 5, h / 2, w / 2 + 6, h / 2 + 1, 0xFF00FFAA);
            Gui.drawRect(w / 2, h / 2 - 5, w / 2 + 1, h / 2 + 6, 0xFF00FFAA);
        }
    }

    static void key(String s, int x, int y, boolean down) {
        Gui.drawRect(x, y, x + 20, y + 20, down ? 0xCC55CCFF : 0x88000000);
        text(s, x + 7, y + 6, -1);
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent e) {
        if (!live.contains("ChestESP") || !solo()) return;
        double x = mc.getRenderManager().viewerPosX, y = mc.getRenderManager().viewerPosY, z = mc.getRenderManager().viewerPosZ;
        GlStateManager.disableTexture2D();
        GlStateManager.disableDepth();
        for (TileEntity t : mc.world.loadedTileEntityList)
            if (t instanceof TileEntityChest || t instanceof TileEntityEnderChest)
                RenderGlobal.drawSelectionBoundingBox(new AxisAlignedBB(t.getPos()).offset(-x, -y, -z), 1, 0.7F, 0, 1);
        GlStateManager.enableDepth();
        GlStateManager.enableTexture2D();
    }

    static class ClickGui extends GuiScreen {
        static final int[][] pos = {{10, 20}, {110, 20}, {210, 20}, {310, 20}};
        int drag = -1, dx, dy;
        String binding;

        @Override
        public void drawScreen(int mx, int my, float pt) {
            drawDefaultBackground();
            if (drag >= 0) { pos[drag][0] = mx - dx; pos[drag][1] = my - dy; }
            for (int c = 0; c < CATS.length; c++) {
                int x = pos[c][0], y = pos[c][1];
                drawRect(x, y, x + 90, y + 14, 0xFF2266AA);
                text(CATS[c][0], x + 4, y + 3, -1);
                for (int i = 1; i < CATS[c].length; i++) {
                    String m = CATS[c][i];
                    int ry = y + i * 14;
                    drawRect(x, ry, x + 90, ry + 14, 0xCC101018);
                    int color = !on.contains(m) ? 0xAAAAAA : CHEATS.contains(m) && !solo() ? 0xFF5555 : 0x55CCFF;
                    String key = m.equals(binding) ? " [...]" : binds.get(m) != 0 ? " [" + Keyboard.getKeyName(binds.get(m)) + "]" : "";
                    text(m + key, x + 4, ry + 3, color);
                }
            }
            text("ЛКМ: вкл/выкл, колёсико: бинд (Del: убрать)", 4, height - 12, 0x888888);
        }

        @Override
        protected void mouseClicked(int mx, int my, int button) {
            for (int c = 0; c < CATS.length; c++) {
                int x = pos[c][0], y = pos[c][1];
                if (mx < x || mx >= x + 90 || my < y) continue;
                int i = (my - y) / 14;
                if (i >= CATS[c].length) continue;
                if (i == 0) { drag = c; dx = mx - x; dy = my - y; }
                else if (button == 0) toggle(CATS[c][i]);
                else if (button == 2) binding = CATS[c][i];
                return;
            }
        }

        @Override
        protected void mouseReleased(int mx, int my, int state) { drag = -1; }

        @Override
        protected void keyTyped(char ch, int k) throws IOException {
            if (binding != null) {
                binds.put(binding, k == Keyboard.KEY_DELETE || k == Keyboard.KEY_ESCAPE ? 0 : k);
                binding = null;
                save();
            } else super.keyTyped(ch, k);
        }

        @Override
        public boolean doesGuiPauseGame() { return false; }
    }
}
