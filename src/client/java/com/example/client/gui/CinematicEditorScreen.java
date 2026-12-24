package com.example.client.gui;

import com.example.client.CinematicPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Editor de cinematicas: vista en vivo, camara libre, barra de tiempo, claves de camara y actores.
 * Se abre con /cine edit <id> (o /cine new <id>).
 */
public class CinematicEditorScreen extends Screen {

    private static final int BTN_H = 18;
    private static final int PANEL_H_CAMERA = 46;  // alto de la linea de tiempo en modo camara
    private static final int PANEL_H_ACTORS = 96;  // y en modo actores (tiene tres filas de marcas)
    private static final int PANEL_H_TEXT = 70;    // y en modo texto y sonido (dos filas)
    private static final int TEXT_TOP = 78;        // donde empieza el panel de subtitulos y audio
    private static final String[] MODE_NAMES = {"camara", "actores", "texto y sonido"};
    private static final int TL_MARGIN = 80;     // espacio a los lados de la barra de tiempo
    private static final int SIDE_X = 6;         // panel izquierdo (claves de camara)
    private static final int SIDE_W = 170;
    private static final int ROW_H = 20;
    private static final int MAX_ACTORS = 8;     // actores que se muestran en la lista
    private static final double LOOK_SENSITIVITY = 0.15;

    private record Btn(String id, String label, int x, int y, int w, int h) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Set<Integer> held = new HashSet<>();
    private long lastNanos = 0;
    private double flySpeed = 6.0; // bloques por segundo de la camara libre
    private boolean scrubbing = false;
    private boolean lookDragging = false;
    private boolean movedPastThreshold = false;
    private int pressX, pressY;
    private int selectedKey = -1;       // clave de camara elegida
    private String selectedActor = null; // actor elegido
    private boolean placing = false;     // herramienta "colocar en el piso"
    private boolean pickingAnim = false; // selector de animaciones abierto
    private List<String> animOptions = new ArrayList<>();
    private int animScroll = 0;
    private int actorTab = 0;       // 0 = Actor, 1 = Pose
    private int poseBoneIndex = 0;
    private int timelineMode = 0;   // 0 = camara, 1 = actores, 2 = texto y sonido
    private int selectedSub = -1;
    private int selectedAudio = -1;
    private String lastSpeaker = "";
    private String pickerTitle = "";
    private java.util.function.Consumer<String> pickerAction = null;
    private String toast = "";
    private long toastUntil = 0;

    public CinematicEditorScreen() {
        super(Component.literal("Editor de cinematicas"));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public boolean shouldCloseOnEsc() { return false; }

    /** Sin fondo: no se desenfoca ni se oscurece el mundo, asi se ve la escena tal cual es. */
    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    private void toast(String text) {
        toast = text;
        toastUntil = System.currentTimeMillis() + 2500;
    }

    // ------------------------------------------------------------ estado
    private boolean hasSelection() {
        return selectedKey >= 0 && selectedKey < CinematicPlayer.cameraKeyCount();
    }

    private CinematicPlayer.ActorInfo selectedActorInfo() {
        return selectedActor == null ? null : CinematicPlayer.actorInfo(selectedActor);
    }

    private int panelTop() { return 30 + BTN_H + 6; }
    private int rowsTop() { return panelTop() + 16; }
    private int actX() { return width - SIDE_W - 6; }
    private int actListTop() { return 54; }

    // ------------------------------------------------------------ botones
    private List<Btn> buttons() {
        if (pickingAnim) return pickerButtons();
        List<Btn> list = new ArrayList<>();

        String[][] top = {
                {"play", CinematicPlayer.isPaused() ? "Reproducir" : "Pausar"},
                {"stop", "Detener"},
                {"cam", CinematicPlayer.isFreeCam() ? "Vista: libre" : "Vista: escena"},
                {"mode", "Linea: " + MODE_NAMES[timelineMode]},
                {"bars", "Barras: " + (CinematicPlayer.barsEnabled() ? "si" : "no")},
                {"save", "Guardar"},
                {"exit", "Salir"}
        };
        int x = 6;
        for (String[] d : top) {
            int w = font.width(d[1]) + 10;
            list.add(new Btn(d[0], d[1], x, 4, w, BTN_H));
            x += w + 4;
        }
        list.add(new Btn("dur-", "-", width - 46, 4, 18, BTN_H));
        list.add(new Btn("dur+", "+", width - 24, 4, 18, BTN_H));

        if (timelineMode == 0) {
            // --- izquierda: claves de camara ---
            list.add(new Btn("addkey", "+ Clave de camara aqui (K)", SIDE_X, 30, SIDE_W, BTN_H));
            if (hasSelection()) {
                int bx = SIDE_X + 96;
                int y = rowsTop();
                list.add(new Btn("k_t-", "-", bx, y, 18, 16));
                list.add(new Btn("k_t+", "+", bx + 22, y, 18, 16));
                y += ROW_H;
                list.add(new Btn("k_s-", "-", bx, y, 18, 16));
                list.add(new Btn("k_s+", "+", bx + 22, y, 18, 16));
                y += ROW_H;
                list.add(new Btn("k_f-", "-", bx, y, 18, 16));
                list.add(new Btn("k_f+", "+", bx + 22, y, 18, 16));
                list.add(new Btn("k_fauto", "auto", bx + 44, y, 30, 16));
                y += ROW_H;
                list.add(new Btn("k_d-", "-", bx, y, 18, 16));
                list.add(new Btn("k_d+", "+", bx + 22, y, 18, 16));
                y += ROW_H;
                list.add(new Btn("k_cut", "cambiar", bx, y, 56, 16));
                y += ROW_H;
                list.add(new Btn("k_ease", "cambiar", bx, y, 56, 16));
                y += ROW_H + 4;
                list.add(new Btn("k_pose", "Actualizar pose a la vista", SIDE_X + 4, y, SIDE_W - 8, 16));
                y += 20;
                list.add(new Btn("k_goto", "Ir a esta clave", SIDE_X + 4, y, SIDE_W - 8, 16));
                y += 20;
                list.add(new Btn("k_del", "Borrar clave", SIDE_X + 4, y, SIDE_W - 8, 16));
            }

        } else if (timelineMode == 1) {
            // --- derecha: actores ---
            int ax = actX();
            list.add(new Btn("a_addnpc", "+ Actor NPC", ax, 30, 82, BTN_H));
            list.add(new Btn("a_addplayer", "+ Jugador", ax + 88, 30, 82, BTN_H));
            List<String> ids = CinematicPlayer.actorIds();
            int y = actListTop();
            for (int i = 0; i < ids.size() && i < MAX_ACTORS; i++) {
                list.add(new Btn("a_sel:" + ids.get(i), ids.get(i), ax, y, SIDE_W, 16));
                y += 18;
            }
            CinematicPlayer.ActorInfo info = selectedActorInfo();
            if (info != null) {
                boolean player = info.type().equals("player");
                int bx = ax + SIDE_W - 60;
                int top0 = actPropsTop(ids.size());
                list.add(new Btn("tab_actor", "Actor", ax, top0 + 18, 56, 16));
                list.add(new Btn("tab_pose", "Pose", ax + 57, top0 + 18, 56, 16));
                list.add(new Btn("tab_eyes", "Ojos", ax + 114, top0 + 18, 56, 16));
                int py = top0 + 38;
                if (actorTab == 0) {
                    list.add(new Btn("a_type", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn(player ? "a_slot" : "a_skin", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    if (!player) {
                        list.add(new Btn("a_model", "cambiar", bx, py, 56, 16));
                        py += ROW_H;
                    }
                    list.add(new Btn("a_hand", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn("a_idle", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn("a_sc-", "-", bx, py, 18, 16));
                    list.add(new Btn("a_sc+", "+", bx + 22, py, 18, 16));
                    py += ROW_H + 4;
                    list.add(new Btn("a_place", "Colocar en el piso: " + (placing ? "si" : "no"), ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("a_face", "Mirar a la camara", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("a_anim", "+ Animacion aqui", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("a_delanim", "Borrar animacion aqui", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("a_delkey", "Borrar clave en este instante", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("a_del", "Borrar actor", ax + 4, py, SIDE_W - 8, 16));
                } else if (actorTab == 1) {
                    list.add(new Btn("p_bone", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    for (String axis : new String[]{"x", "y", "z", "w"}) {
                        list.add(new Btn("p_" + axis + "-", "-", bx, py, 18, 16));
                        list.add(new Btn("p_" + axis + "+", "+", bx + 22, py, 18, 16));
                        py += ROW_H;
                    }
                    py += 4;
                    list.add(new Btn("p_delkey", "Borrar pose del hueso aqui", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("p_clear", "Borrar toda la pose", ax + 4, py, SIDE_W - 8, 16));
                } else {
                    list.add(new Btn("e_on", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn("e_blink", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn("e_look", "cambiar", bx, py, 56, 16));
                    py += ROW_H;
                    list.add(new Btn("e_lids", "cambiar", bx, py, 56, 16));
                    py += ROW_H * 2 + 4; // la fila siguiente es solo el estado del atlas
                    list.add(new Btn("e_delkey", "Borrar clave de ojos aqui", ax + 4, py, SIDE_W - 8, 16));
                    py += 20;
                    list.add(new Btn("e_pick", "Elegir pixeles de los ojos", ax + 4, py, SIDE_W - 8, 16));
                }
            }
        } else {
            textButtons(list);
        }
        return list;
    }

    private int actPropsTop(int actorCount) {
        return actListTop() + Math.min(actorCount, MAX_ACTORS) * 18 + 8;
    }

    private void onButton(String id) {
        switch (id) {
            case "play" -> CinematicPlayer.togglePause();
            case "stop" -> {
                CinematicPlayer.pausePlayback();
                CinematicPlayer.seek(0);
            }
            case "cam" -> CinematicPlayer.setFreeCam(!CinematicPlayer.isFreeCam());
            case "bars" -> CinematicPlayer.toggleBars();
            case "mode" -> timelineMode = (timelineMode + 1) % 3;
            case "save" -> {
                String error = CinematicPlayer.save();
                toast(error == null ? "Guardado: " + CinematicPlayer.currentId() + ".json" : "Error al guardar: " + error);
            }
            case "exit" -> CinematicPlayer.stop();
            case "dur-" -> CinematicPlayer.adjustDuration(-0.5);
            case "dur+" -> CinematicPlayer.adjustDuration(0.5);
            case "addkey" -> selectedKey = CinematicPlayer.addCameraKey(CinematicPlayer.timeSeconds());
            default -> {
                if (id.startsWith("e_")) onEyeButton(id);
                else if (id.startsWith("s_") || id.startsWith("u_")) onTextButton(id);
                else if (id.startsWith("p_") || id.startsWith("tab_")) onPoseButton(id);
                else if (id.startsWith("an:") || id.equals("an_cancel")) onPickerButton(id);
                else if (id.startsWith("a_")) onActorButton(id);
                else onKeyButton(id);
            }
        }
    }

    private void onKeyButton(String id) {
        if (!hasSelection()) return;
        switch (id) {
            case "k_t-" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "t", -0.1);
            case "k_t+" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "t", 0.1);
            case "k_s-" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "shake", -0.5);
            case "k_s+" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "shake", 0.5);
            case "k_f-" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "fov", -5);
            case "k_f+" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "fov", 5);
            case "k_fauto" -> selectedKey = CinematicPlayer.setKeyFovAuto(selectedKey);
            case "k_d-" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "fade", -0.1);
            case "k_d+" -> selectedKey = CinematicPlayer.adjustKey(selectedKey, "fade", 0.1);
            case "k_cut" -> selectedKey = CinematicPlayer.toggleKeyCut(selectedKey);
            case "k_ease" -> selectedKey = CinematicPlayer.cycleKeyEase(selectedKey);
            case "k_pose" -> {
                if (!CinematicPlayer.isFreeCam()) toast("Pasa a la vista libre para actualizar la pose");
                else selectedKey = CinematicPlayer.setKeyPoseFromView(selectedKey);
            }
            case "k_goto" -> CinematicPlayer.seek(CinematicPlayer.cameraKeyInfo(selectedKey).t());
            case "k_del" -> {
                CinematicPlayer.deleteCameraKey(selectedKey);
                selectedKey = -1;
            }
            default -> { }
        }
    }

    private void onEyeButton(String id) {
        if (selectedActor == null) return;
        double t = CinematicPlayer.timeSeconds();
        switch (id) {
            case "e_on" -> CinematicPlayer.toggleEyes(selectedActor);
            case "e_blink" -> CinematicPlayer.toggleBlink(selectedActor);
            case "e_look" -> CinematicPlayer.cycleEyeLook(selectedActor, t);
            case "e_lids" -> CinematicPlayer.cycleEyeLids(selectedActor, t);
            case "e_delkey" -> CinematicPlayer.deleteEyeKeyNear(selectedActor, t);
            case "e_pick" -> {
                CinematicPlayer.FaceData face = CinematicPlayer.loadFace(selectedActor);
                if (face == null) toast("El actor necesita una skin propia (pestana Actor)");
                else Minecraft.getInstance().setScreen(new EyePickScreen(this, selectedActor, face));
            }
            default -> { }
        }
    }

    private void onPoseButton(String id) {
        switch (id) {
            case "tab_actor" -> actorTab = 0;
            case "tab_pose" -> actorTab = 1;
            case "tab_eyes" -> actorTab = 2;
            default -> {
                if (selectedActor == null) return;
                String bone = CinematicPlayer.POSE_BONES[poseBoneIndex];
                double t = CinematicPlayer.timeSeconds();
                switch (id) {
                    case "p_bone" -> poseBoneIndex = (poseBoneIndex + 1) % CinematicPlayer.POSE_BONES.length;
                    case "p_x-" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 0, -5);
                    case "p_x+" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 0, 5);
                    case "p_y-" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 1, -5);
                    case "p_y+" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 1, 5);
                    case "p_z-" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 2, -5);
                    case "p_z+" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 2, 5);
                    case "p_w-" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 3, -5);
                    case "p_w+" -> CinematicPlayer.nudgePose(selectedActor, bone, t, 3, 5);
                    case "p_delkey" -> CinematicPlayer.deletePoseKey(selectedActor, bone, t);
                    case "p_clear" -> CinematicPlayer.clearActorPose(selectedActor);
                    default -> { }
                }
            }
        }
    }

    private void onActorButton(String id) {
        if (id.startsWith("a_sel:")) {
            selectedActor = id.substring("a_sel:".length());
            return;
        }
        switch (id) {
            case "a_addnpc", "a_addplayer" -> {
                selectedActor = CinematicPlayer.addActor(id.equals("a_addplayer") ? "player" : "npc");
                placing = true;
                toast("Pasa a la vista libre y hace clic en el piso para colocar a " + selectedActor);
            }
            default -> onSelectedActorButton(id);
        }
    }

    private void onSelectedActorButton(String id) {
        if (selectedActor == null) return;
        switch (id) {
            case "a_type" -> CinematicPlayer.toggleActorType(selectedActor);
            case "a_slot" -> CinematicPlayer.cycleActorSlot(selectedActor);
            case "a_skin" -> CinematicPlayer.cycleActorSkin(selectedActor);
            case "a_model" -> CinematicPlayer.cycleActorModel(selectedActor);
            case "a_hand" -> CinematicPlayer.cycleActorHand(selectedActor);
            case "a_idle" -> CinematicPlayer.toggleActorIdle(selectedActor);
            case "a_sc-" -> CinematicPlayer.adjustActorScale(selectedActor, -0.1f);
            case "a_sc+" -> CinematicPlayer.adjustActorScale(selectedActor, 0.1f);
            case "a_place" -> placing = !placing;
            case "a_face" -> CinematicPlayer.faceActorTowards(selectedActor, CinematicPlayer.timeSeconds(), CinematicPlayer.cameraPosition());
            case "a_anim" -> openAnimationPicker();
            case "a_delanim" -> CinematicPlayer.deleteEventNear(selectedActor, CinematicPlayer.timeSeconds());
            case "a_delkey" -> CinematicPlayer.deleteActorKeyNear(selectedActor, CinematicPlayer.timeSeconds());
            case "a_del" -> {
                CinematicPlayer.deleteActor(selectedActor);
                selectedActor = null;
                placing = false;
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------ selector de opciones (animaciones, sonidos)
    private int pickerW() { return 220; }
    private int pickerH() { return Math.min(height - 60, 300); }
    private int pickerX() { return (width - pickerW()) / 2; }
    private int pickerY() { return (height - pickerH()) / 2; }
    private int pickerVisibleRows() { return Math.max(1, (pickerH() - 22 - 26) / 14); }

    private void openPicker(String title, List<String> options, java.util.function.Consumer<String> action) {
        pickerTitle = title;
        animOptions = options;
        animScroll = 0;
        pickerAction = action;
        pickingAnim = true;
    }

    private void openAnimationPicker() {
        String actor = selectedActor;
        double t = CinematicPlayer.timeSeconds();
        openPicker("Animacion para " + actor + " (rueda: desplazar)", CinematicPlayer.availableAnimations(), name -> {
            CinematicPlayer.addEvent(actor, t, name);
            CinematicPlayer.previewAnimation(actor, name); // se ve de inmediato como queda
            toast(String.format(Locale.ROOT, "%s: '%s' en t=%.1fs", actor, name, t));
        });
    }

    private List<Btn> pickerButtons() {
        List<Btn> list = new ArrayList<>();
        int rows = pickerVisibleRows();
        int y = pickerY() + 22;
        for (int i = 0; i < rows && animScroll + i < animOptions.size(); i++) {
            String label = animOptions.get(animScroll + i).replace("enzoland-5-mod:", "");
            list.add(new Btn("an:" + (animScroll + i), label, pickerX() + 4, y, pickerW() - 8, 13));
            y += 14;
        }
        list.add(new Btn("an_cancel", "Cancelar", pickerX() + pickerW() / 2 - 35, pickerY() + pickerH() - 22, 70, 16));
        return list;
    }

    private void onPickerButton(String id) {
        if (id.equals("an_cancel")) {
            pickingAnim = false;
            return;
        }
        int index = Integer.parseInt(id.substring(3));
        pickingAnim = false;
        if (index >= 0 && index < animOptions.size() && pickerAction != null) {
            pickerAction.accept(animOptions.get(index));
        }
    }

    private void renderPicker(GuiGraphics g) {
        g.fill(0, 0, width, height, 0x90000000);
        g.fill(pickerX(), pickerY(), pickerX() + pickerW(), pickerY() + pickerH(), 0xF0101010);
        g.drawString(font, pickerTitle, pickerX() + 6, pickerY() + 6, 0xFF9FE870, true);
        if (animOptions.isEmpty()) {
            g.drawString(font, "No hay opciones disponibles", pickerX() + 6, pickerY() + 30, 0xFFFFAAAA, true);
            g.drawString(font, "(revisa las carpetas del mod)", pickerX() + 6, pickerY() + 42, 0xFFAAAAAA, true);
        }
    }

    // ------------------------------------------------------------ modo texto y sonido
    @Override
    protected void init() {
        held.clear(); // al volver de una ventana de texto no queda ninguna tecla "apretada"
    }

    private void prompt(String title, String initial, java.util.function.Consumer<String> onOk) {
        Minecraft.getInstance().setScreen(new TextPromptScreen(this, title, initial, onOk));
    }

    private void textButtons(List<Btn> list) {
        list.add(new Btn("s_add", "+ Subtitulo aqui", SIDE_X, 30, SIDE_W, BTN_H));
        list.add(new Btn("u_add", "+ Audio aqui", SIDE_X, 52, SIDE_W, BTN_H));
        int bx = SIDE_X + 96;
        int y = TEXT_TOP + 16;
        if (selectedSub >= 0 && selectedSub < CinematicPlayer.subtitleCount()) {
            list.add(new Btn("s_t-", "-", bx, y, 18, 16));
            list.add(new Btn("s_t+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("s_d-", "-", bx, y, 18, 16));
            list.add(new Btn("s_d+", "+", bx + 22, y, 18, 16));
            y += ROW_H + 28;
            list.add(new Btn("s_edit", "Editar texto", SIDE_X + 4, y, SIDE_W - 8, 16));
            y += 20;
            list.add(new Btn("s_who", "Editar quien habla", SIDE_X + 4, y, SIDE_W - 8, 16));
            y += 20;
            list.add(new Btn("s_del", "Borrar subtitulo", SIDE_X + 4, y, SIDE_W - 8, 16));
        } else if (selectedAudio >= 0 && selectedAudio < CinematicPlayer.audioCount()) {
            list.add(new Btn("u_t-", "-", bx, y, 18, 16));
            list.add(new Btn("u_t+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("u_v-", "-", bx, y, 18, 16));
            list.add(new Btn("u_v+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("u_fi-", "-", bx, y, 18, 16));
            list.add(new Btn("u_fi+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("u_fo-", "-", bx, y, 18, 16));
            list.add(new Btn("u_fo+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("u_l-", "-", bx, y, 18, 16));
            list.add(new Btn("u_l+", "+", bx + 22, y, 18, 16));
            y += ROW_H;
            list.add(new Btn("u_r-", "-", bx, y, 18, 16));
            list.add(new Btn("u_r+", "+", bx + 22, y, 18, 16));
            y += ROW_H + 26;
            list.add(new Btn("u_test", "Probar sonido", SIDE_X + 4, y, SIDE_W - 8, 16));
            y += 20;
            list.add(new Btn("u_del", "Borrar audio", SIDE_X + 4, y, SIDE_W - 8, 16));
        }
    }

    private void onTextButton(String id) {
        double t = CinematicPlayer.timeSeconds();
        switch (id) {
            case "s_add" -> prompt("Quien habla (vacio = nadie)", lastSpeaker, who -> {
                lastSpeaker = who;
                prompt("Texto del subtitulo", "", text -> {
                    if (text.isBlank()) return;
                    selectedSub = CinematicPlayer.addSubtitle(t, who, text);
                    selectedAudio = -1;
                });
            });
            case "u_add" -> openPicker("Audio (rueda: desplazar)", CinematicPlayer.availableSounds(), sound -> {
                selectedAudio = CinematicPlayer.addAudio(t, sound);
                selectedSub = -1;
                CinematicPlayer.previewAudio(selectedAudio);
            });
            default -> onSelectedTextButton(id);
        }
    }

    private void onSelectedTextButton(String id) {
        switch (id) {
            case "s_t-" -> selectedSub = CinematicPlayer.adjustSubtitle(selectedSub, "t", -0.1);
            case "s_t+" -> selectedSub = CinematicPlayer.adjustSubtitle(selectedSub, "t", 0.1);
            case "s_d-" -> selectedSub = CinematicPlayer.adjustSubtitle(selectedSub, "duration", -0.5);
            case "s_d+" -> selectedSub = CinematicPlayer.adjustSubtitle(selectedSub, "duration", 0.5);
            case "s_edit" -> {
                CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(selectedSub);
                int index = selectedSub;
                if (sub != null) prompt("Texto del subtitulo", sub.text(), text -> {
                    if (!text.isBlank()) selectedSub = CinematicPlayer.setSubtitleText(index, text);
                });
            }
            case "s_who" -> {
                CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(selectedSub);
                int index = selectedSub;
                if (sub != null) prompt("Quien habla (vacio = nadie)", sub.speaker(), who -> {
                    lastSpeaker = who;
                    selectedSub = CinematicPlayer.setSubtitleSpeaker(index, who);
                });
            }
            case "s_del" -> {
                CinematicPlayer.deleteSubtitle(selectedSub);
                selectedSub = -1;
            }
            case "u_t-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "t", -0.1);
            case "u_t+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "t", 0.1);
            case "u_v-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "volume", -0.1);
            case "u_v+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "volume", 0.1);
            case "u_fi-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "fadein", -0.5);
            case "u_fi+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "fadein", 0.5);
            case "u_fo-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "fadeout", -0.5);
            case "u_fo+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "fadeout", 0.5);
            case "u_l-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "length", -1.0);
            case "u_l+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "length", 1.0);
            case "u_r-" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "reverb", -0.1);
            case "u_r+" -> selectedAudio = CinematicPlayer.adjustAudio(selectedAudio, "reverb", 0.1);
            case "u_test" -> CinematicPlayer.previewAudio(selectedAudio);
            case "u_del" -> {
                CinematicPlayer.deleteAudio(selectedAudio);
                selectedAudio = -1;
            }
            default -> { }
        }
    }

    private void renderTextPanel(GuiGraphics g) {
        CinematicPlayer.SubtitleInfo sub = selectedSub >= 0 ? CinematicPlayer.subtitleInfo(selectedSub) : null;
        CinematicPlayer.AudioInfo audio = (sub == null && selectedAudio >= 0) ? CinematicPlayer.audioInfo(selectedAudio) : null;
        if (sub == null && audio == null) {
            g.drawString(font, "Elegi una marca de la linea", SIDE_X + 4, TEXT_TOP + 4, 0xFFAAAAAA, true);
            g.drawString(font, "o agrega una con los botones", SIDE_X + 4, TEXT_TOP + 16, 0xFFAAAAAA, true);
            return;
        }
        int y0 = TEXT_TOP + 16;
        int bottom = sub != null ? y0 + 2 * ROW_H + 28 + 3 * 20 : y0 + 6 * ROW_H + 26 + 2 * 20;
        g.fill(SIDE_X, TEXT_TOP, SIDE_X + SIDE_W, bottom, 0xB0000000);
        if (sub != null) {
            g.drawString(font, String.format(Locale.ROOT, "Subtitulo %d de %d", selectedSub + 1, CinematicPlayer.subtitleCount()),
                    SIDE_X + 4, TEXT_TOP + 4, 0xFF7FC8FF, true);
            g.drawString(font, String.format(Locale.ROOT, "Tiempo %.2fs", sub.t()), SIDE_X + 4, y0 + 4, 0xFFFFFFFF, true);
            g.drawString(font, String.format(Locale.ROOT, "Duracion %.1fs", sub.duration()), SIDE_X + 4, y0 + ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, "Habla: " + shortName(sub.speaker().isEmpty() ? null : sub.speaker(), 18),
                    SIDE_X + 4, y0 + 2 * ROW_H + 2, 0xFFCCCCCC, true);
            g.drawString(font, shortName(sub.text(), 26), SIDE_X + 4, y0 + 2 * ROW_H + 14, 0xFFCCCCCC, true);
        } else {
            g.drawString(font, String.format(Locale.ROOT, "Audio %d de %d", selectedAudio + 1, CinematicPlayer.audioCount()),
                    SIDE_X + 4, TEXT_TOP + 4, 0xFFFFB347, true);
            g.drawString(font, String.format(Locale.ROOT, "Tiempo %.2fs", audio.t()), SIDE_X + 4, y0 + 4, 0xFFFFFFFF, true);
            g.drawString(font, String.format(Locale.ROOT, "Volumen %.1f", audio.volume()), SIDE_X + 4, y0 + ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, String.format(Locale.ROOT, "Fade in %.1fs", audio.fadeIn()), SIDE_X + 4, y0 + 2 * ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, String.format(Locale.ROOT, "Fade out %.1fs", audio.fadeOut()), SIDE_X + 4, y0 + 3 * ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, audio.length() > 0 ? String.format(Locale.ROOT, "Dura %.0fs", audio.length()) : "Dura: auto",
                    SIDE_X + 4, y0 + 4 * ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, String.format(Locale.ROOT, "Reverb %d%%", Math.round(audio.reverb() * 100)), SIDE_X + 4, y0 + 5 * ROW_H + 4, 0xFFFFFFFF, true);
            g.drawString(font, shortName(audio.sound().replace("enzoland-5-mod:", ""), 26), SIDE_X + 4, y0 + 6 * ROW_H + 2, 0xFFCCCCCC, true);
            if (audio.reverb() > 0 && !CinematicPlayer.isStreamed(audio.sound())) {
                g.drawString(font, "Reverb: falta stream:true en sounds.json", SIDE_X + 4, y0 + 6 * ROW_H + 14, 0xFFFF8080, true);
            }
        }
    }

    /** Indice de la marca de subtitulo (row 0) o de audio (row 1) bajo el mouse, o -1. */
    private int textMarkAt(int mx, int my, int row) {
        int y = tlY();
        int ry = y + 10 + row * 14;
        if (my < ry - 2 || my > ry + 10) return -1;
        double dur = Math.max(0.001, CinematicPlayer.duration());
        int w = tlX1() - tlX0();
        List<Double> times = row == 0 ? CinematicPlayer.subtitleTimes() : CinematicPlayer.audioTimes();
        for (int i = 0; i < times.size(); i++) {
            int kx = tlX0() + (int) (w * Math.min(1.0, times.get(i) / dur));
            if (Math.abs(mx - kx) <= 5) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------ dibujo
    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (!CinematicPlayer.isActive()) return;
        updateFlight();

        // Lo que se ve en la escena final: fundido, subtitulos y barras (las barras solo en la vista de escena).
        CinematicScreen.renderOverlay(g, width, height,
                !CinematicPlayer.isFreeCam() && CinematicPlayer.showBars());

        if (timelineMode == 0) {
            if (hasSelection()) renderKeyPanel(g);
        } else if (timelineMode == 1) {
            renderActorPanel(g);
        } else {
            renderTextPanel(g);
        }
        if (pickingAnim) renderPicker(g);

        for (Btn b : buttons()) {
            boolean hover = b.contains(mouseX, mouseY);
            boolean chosen = (selectedActor != null && b.id().equals("a_sel:" + selectedActor))
                    || (b.id().equals("tab_actor") && actorTab == 0) || (b.id().equals("tab_pose") && actorTab == 1) || (b.id().equals("tab_eyes") && actorTab == 2);
            int bg = chosen ? 0xE0406080 : (hover ? 0xE0505050 : 0xC0202020);
            g.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), bg);
            g.fill(b.x(), b.y() + b.h() - 1, b.x() + b.w(), b.y() + b.h(), 0xFFFFD27F);
            int tx = b.x() + (b.w() - font.width(b.label())) / 2;
            g.drawString(font, b.label(), tx, b.y() + (b.h() - 8) / 2, 0xFFFFFFFF, true);
        }

        String durLabel = String.format(Locale.ROOT, "Duracion %.1fs", CinematicPlayer.duration());
        g.drawString(font, durLabel, width - 46 - 8 - font.width(durLabel), 9, 0xFFFFFFFF, true);

        if (timelineMode == 1 && placing && selectedActor != null) {
            String hint = String.format(Locale.ROOT, "Clic en el piso para colocar a %s en t=%.1fs", selectedActor, CinematicPlayer.timeSeconds());
            g.drawString(font, hint, (width - font.width(hint)) / 2, 30, 0xFF9FE870, true);
        }
        if (System.currentTimeMillis() < toastUntil) {
            g.drawString(font, toast, (width - font.width(toast)) / 2, 44, 0xFFFFD27F, true);
        }

        renderTimeline(g);
    }

    private void renderKeyPanel(GuiGraphics g) {
        CinematicPlayer.KeyInfo k = CinematicPlayer.cameraKeyInfo(selectedKey);
        if (k == null) return;
        int top = panelTop();
        int bottom = rowsTop() + 6 * ROW_H + 4 + 3 * 20;
        g.fill(SIDE_X, top, SIDE_X + SIDE_W, bottom, 0xB0000000);
        g.drawString(font, String.format(Locale.ROOT, "Clave %d de %d", selectedKey + 1, CinematicPlayer.cameraKeyCount()),
                SIDE_X + 4, top + 4, 0xFFFFD27F, true);

        int y = rowsTop();
        String[] labels = {
                String.format(Locale.ROOT, "Tiempo %.2fs", k.t()),
                String.format(Locale.ROOT, "Shake %.1f", k.shake()),
                k.fov() == null ? "FOV auto" : String.format(Locale.ROOT, "FOV %.0f", k.fov()),
                String.format(Locale.ROOT, "Fundido %.1f", k.fade()),
                "Corte: " + (k.cut() ? "si" : "no"),
                "Suavizado: " + k.ease()
        };
        for (String label : labels) {
            g.drawString(font, label, SIDE_X + 4, y + 4, 0xFFFFFFFF, true);
            y += ROW_H;
        }
    }

    private static String lookName(String look) {
        return switch (look) {
            case "left" -> "izquierda";
            case "right" -> "derecha";
            case "up" -> "arriba";
            case "down" -> "abajo";
            case "camera" -> "camara";
            default -> "frente";
        };
    }

    private static String lidsName(String lids) {
        return switch (lids) {
            case "half" -> "entornados";
            case "closed" -> "cerrados";
            default -> "normales";
        };
    }

    private static String shortName(String s, int max) {
        return s == null ? "ninguno" : (s.length() <= max ? s : s.substring(0, max - 1) + ".");
    }

    private void renderActorPanel(GuiGraphics g) {
        int ax = actX();
        List<String> ids = CinematicPlayer.actorIds();
        CinematicPlayer.ActorInfo info = selectedActorInfo();
        if (ids.isEmpty()) {
            g.drawString(font, "Sin actores todavia", ax + 4, actListTop() + 4, 0xFFAAAAAA, true);
        }
        if (ids.size() > MAX_ACTORS) {
            g.drawString(font, "(+" + (ids.size() - MAX_ACTORS) + " mas)", ax + 4, actPropsTop(ids.size()) - 10, 0xFFAAAAAA, true);
        }
        if (info == null) return;

        boolean player = info.type().equals("player");
        int top = actPropsTop(ids.size());
        int bottom = actorTab == 0
                ? top + 38 + (player ? 5 : 6) * ROW_H + 4 + 6 * 20
                : (actorTab == 1 ? top + 38 + 5 * ROW_H + 4 + 2 * 20 + 4 : top + 38 + 5 * ROW_H + 4 + 2 * 20 + 4);
        g.fill(ax, top, ax + SIDE_W, bottom, 0xB0000000);
        g.drawString(font, info.id() + (info.keyCount() == 0 ? " (sin posicion)" : ""), ax + 4, top + 4, 0xFF9FE870, true);

        List<String> labels = new ArrayList<>();
        if (actorTab == 2) {
            CinematicPlayer.EyeInfo eyes = CinematicPlayer.eyeInfo(info.id(), CinematicPlayer.timeSeconds());
            labels.add("Ojos: " + (eyes.on() ? "si" : "no"));
            labels.add("Pestaneo: " + (eyes.blink() ? "si" : "no"));
            labels.add("Mirar: " + lookName(eyes.look()));
            labels.add("Parpados: " + lidsName(eyes.lids()));
            labels.add(eyes.selection() ? "Pixeles: elegidos" : (eyes.atlas() ? "Atlas: ok" : "Sin pixeles ni atlas"));
        } else if (actorTab == 1) {
            String bone = CinematicPlayer.POSE_BONES[poseBoneIndex];
            float[] v = CinematicPlayer.poseValueAt(info.id(), bone, CinematicPlayer.timeSeconds());
            labels.add("Hueso: " + bone);
            labels.add(String.format(Locale.ROOT, "X cabeceo %.0f", v[0]));
            labels.add(String.format(Locale.ROOT, "Y giro %.0f", v[1]));
            labels.add(String.format(Locale.ROOT, "Z inclin. %.0f", v[2]));
            labels.add(String.format(Locale.ROOT, "W doblez %.0f", v[3]));
        } else {
            labels.add("Tipo: " + (player ? "jugador" : "NPC"));
            if (player) {
                labels.add("Puesto: " + info.slot());
            } else {
                labels.add("Skin: " + shortName(info.skin(), 10));
                labels.add("Modelo: " + info.model());
            }
            labels.add("Mano: " + shortName(info.mainHand() == null ? null : info.mainHand().replace("minecraft:", ""), 10));
            labels.add("Stand: " + (info.idle() ? "si" : "no"));
            labels.add(String.format(Locale.ROOT, "Escala %.1f", info.scale()));
        }

        int y = top + 38;
        for (String label : labels) {
            g.drawString(font, label, ax + 4, y + 4, 0xFFFFFFFF, true);
            y += ROW_H;
        }
    }

    private int tlX0() { return TL_MARGIN; }
    private int tlX1() { return width - TL_MARGIN; }
    private int panelH() { return timelineMode == 1 ? PANEL_H_ACTORS : (timelineMode == 2 ? PANEL_H_TEXT : PANEL_H_CAMERA); }
    private int tlY() { return height - panelH() + 22; }

    private void renderTimeline(GuiGraphics g) {
        int top = height - panelH();
        g.fill(0, top, width, height, 0xB0000000);

        String help = CinematicPlayer.isFreeCam()
                ? String.format(Locale.ROOT, "WASD mover | Espacio / Mayus subir y bajar | arrastrar para girar | rueda = velocidad (%.1f b/s) | T = cambiar de linea", flySpeed)
                : "Vista de escena: asi se ve la cinematica final | T = cambiar de linea";
        g.drawString(font, help, 6, top - 12, 0xFFCCCCCC, true);

        double dur = Math.max(0.001, CinematicPlayer.duration());
        double t = CinematicPlayer.timeSeconds();
        int x0 = tlX0(), x1 = tlX1(), y = tlY();
        int w = x1 - x0;

        g.fill(x0, y, x1, y + 6, 0xFF404040);
        int fillW = (int) (w * Math.min(1.0, t / dur));
        g.fill(x0, y, x0 + fillW, y + 6, 0xFF6FA8FF);

        if (timelineMode == 0) {
            // linea de la camara: claves doradas (la elegida va resaltada), subtitulos y animaciones como referencia
            List<Double> keyTimes = CinematicPlayer.cameraKeyTimes();
            for (int i = 0; i < keyTimes.size(); i++) {
                int kx = x0 + (int) (w * Math.min(1.0, keyTimes.get(i) / dur));
                if (i == selectedKey) g.fill(kx - 3, y - 12, kx + 4, y - 2, 0xFFFFFFFF);
                g.fill(kx - 2, y - 11, kx + 3, y - 3, 0xFFFFD27F);
            }
            for (double k : CinematicPlayer.subtitleTimes()) {
                int kx = x0 + (int) (w * Math.min(1.0, k / dur));
                g.fill(kx - 1, y + 9, kx + 2, y + 13, 0xFF7FC8FF);
            }
            for (double k : CinematicPlayer.eventTimes()) {
                int kx = x0 + (int) (w * Math.min(1.0, k / dur));
                g.fill(kx - 1, y + 14, kx + 2, y + 18, 0xFFFF7F7F);
            }
        } else if (timelineMode == 1) {
            // linea de los actores: tres filas con las claves del actor elegido
            String[] names = {"Posicion", "Pose", "Animaciones", "Ojos"};
            int[] colors = {0xFF9FE870, 0xFFC08FFF, 0xFFFF7F7F, 0xFFFFE066};
            List<List<Double>> rows = actorRows();
            for (int r = 0; r < 4; r++) {
                int ry = y + 10 + r * 14;
                g.fill(x0, ry + 3, x1, ry + 4, 0xFF303030);
                g.drawString(font, names[r], 6, ry, 0xFFAAAAAA, true);
                for (double k : rows.get(r)) {
                    int kx = x0 + (int) (w * Math.min(1.0, k / dur));
                    g.fill(kx - 2, ry, kx + 3, ry + 8, colors[r]);
                }
            }
            if (selectedActor == null) {
                g.drawString(font, "Elegi un actor para ver sus claves", x0 + 6, y + 12, 0xFFAAAAAA, true);
            }
            for (double k : CinematicPlayer.cameraKeyTimes()) { // claves de camara, tenues, solo de referencia
                int kx = x0 + (int) (w * Math.min(1.0, k / dur));
                g.fill(kx - 1, y - 6, kx + 2, y - 2, 0xA0FFD27F);
            }
        } else {
            // linea de texto y sonido: subtitulos y audio
            String[] names = {"Subtitulos", "Audio"};
            int[] colors = {0xFF7FC8FF, 0xFFFFB347};
            List<List<Double>> rows = List.of(CinematicPlayer.subtitleTimes(), CinematicPlayer.audioTimes());
            int[] chosen = {selectedSub, selectedAudio};
            for (int r = 0; r < 2; r++) {
                int ry = y + 10 + r * 14;
                g.fill(x0, ry + 3, x1, ry + 4, 0xFF303030);
                g.drawString(font, names[r], 6, ry, 0xFFAAAAAA, true);
                List<Double> times = rows.get(r);
                for (int i = 0; i < times.size(); i++) {
                    int kx = x0 + (int) (w * Math.min(1.0, times.get(i) / dur));
                    if (i == chosen[r]) g.fill(kx - 3, ry - 1, kx + 4, ry + 9, 0xFFFFFFFF);
                    g.fill(kx - 2, ry, kx + 3, ry + 8, colors[r]);
                }
            }
        }

        int knobX = x0 + fillW;
        g.fill(knobX - 2, y - 5, knobX + 3, y + 11, 0xFFFFFFFF);

        g.drawString(font, format(t), 6, y - 1, 0xFFFFFFFF, true);
        g.drawString(font, format(dur), x1 + 8, y - 1, 0xFFAAAAAA, true);
    }

    /** Claves del actor elegido, por fila: posicion, pose y animaciones. */
    private List<List<Double>> actorRows() {
        if (selectedActor == null) return List.of(List.of(), List.of(), List.of(), List.of());
        return List.of(CinematicPlayer.actorKeyTimes(selectedActor),
                CinematicPlayer.poseKeyTimes(selectedActor),
                CinematicPlayer.actorEventTimes(selectedActor),
                CinematicPlayer.eyeKeyTimes(selectedActor));
    }

    private static String format(double seconds) {
        int minutes = (int) (seconds / 60);
        double rest = seconds - minutes * 60;
        return String.format(Locale.ROOT, "%d:%04.1f", minutes, rest);
    }

    // ------------------------------------------------------------ camara libre
    private void updateFlight() {
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0.016 : Math.min(0.1, (now - lastNanos) / 1_000_000_000.0);
        lastNanos = now;
        if (!CinematicPlayer.isFreeCam()) return;

        double yaw = Math.toRadians(CinematicPlayer.freeYaw());
        double pitch = Math.toRadians(CinematicPlayer.freePitch());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw); // derecha de la camara

        double mx = 0, my = 0, mz = 0;
        if (held.contains(GLFW.GLFW_KEY_W)) { mx += fx; my += fy; mz += fz; }
        if (held.contains(GLFW.GLFW_KEY_S)) { mx -= fx; my -= fy; mz -= fz; }
        if (held.contains(GLFW.GLFW_KEY_D)) { mx += rx; mz += rz; }
        if (held.contains(GLFW.GLFW_KEY_A)) { mx -= rx; mz -= rz; }
        if (held.contains(GLFW.GLFW_KEY_SPACE)) my += 1;
        if (held.contains(GLFW.GLFW_KEY_LEFT_SHIFT)) my -= 1;

        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len > 0.0001) {
            double scale = flySpeed * dt / len;
            CinematicPlayer.moveFreeCam(mx * scale, my * scale, mz * scale);
        }
    }

    // ------------------------------------------------------------ elegir un punto del piso con el mouse
    /** Lanza un rayo desde la camara libre a traves del punto de pantalla y devuelve donde pega en un bloque (o null). */
    private Vec3 pickGround(int mx, int my) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;

        double tan = Math.tan(Math.toRadians((double) mc.options.fov().get()) / 2.0); // FOV vertical
        double aspect = (double) width / (double) height;
        double nx = (2.0 * mx / width - 1.0) * tan * aspect;
        double ny = (1.0 - 2.0 * my / height) * tan;

        double yaw = Math.toRadians(CinematicPlayer.freeYaw());
        double pitch = Math.toRadians(CinematicPlayer.freePitch());
        Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(forward);
        Vec3 dir = forward.add(right.scale(nx)).add(up.scale(ny)).normalize();

        Vec3 from = CinematicPlayer.cameraPosition();
        Vec3 to = from.add(dir.scale(128.0));
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return null;
        return hit.getLocation();
    }

    // ------------------------------------------------------------ entrada
    private boolean overTimeline(int mx, int my) {
        return my >= height - panelH() - 6 && mx >= tlX0() - 6 && mx <= tlX1() + 6;
    }

    /** Indice de la clave de camara cuya marca esta bajo el mouse, o -1. */
    private int keyAt(int mx, int my) {
        if (timelineMode != 0) return -1;
        int y = tlY();
        if (my < y - 14 || my > y + 2) return -1;
        double dur = Math.max(0.001, CinematicPlayer.duration());
        int w = tlX1() - tlX0();
        List<Double> times = CinematicPlayer.cameraKeyTimes();
        for (int i = 0; i < times.size(); i++) {
            int kx = tlX0() + (int) (w * Math.min(1.0, times.get(i) / dur));
            if (Math.abs(mx - kx) <= 5) return i;
        }
        return -1;
    }

    /** Instante de la marca (posicion, pose o animacion del actor elegido) que esta bajo el mouse, o -1. */
    private double actorKeyTimeAt(int mx, int my) {
        if (selectedActor == null || timelineMode != 1) return -1;
        int y = tlY();
        double dur = Math.max(0.001, CinematicPlayer.duration());
        int w = tlX1() - tlX0();
        List<List<Double>> rows = actorRows();
        for (int r = 0; r < 4; r++) {
            int ry = y + 10 + r * 14;
            if (my < ry - 2 || my > ry + 10) continue;
            for (double k : rows.get(r)) {
                int kx = tlX0() + (int) (w * Math.min(1.0, k / dur));
                if (Math.abs(mx - kx) <= 5) return k;
            }
        }
        return -1;
    }

    private void seekFromMouse(int mx) {
        double u = (mx - tlX0()) / (double) (tlX1() - tlX0());
        CinematicPlayer.seek(Math.max(0.0, Math.min(1.0, u)) * CinematicPlayer.duration());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x(), my = (int) event.y();
        for (Btn b : buttons()) {
            if (b.contains(mx, my)) {
                onButton(b.id());
                return true;
            }
        }
        if (pickingAnim) return true; // con el selector abierto no se toca nada mas
        if (overTimeline(mx, my)) {
            int hit = keyAt(mx, my);
            if (hit >= 0) { // clic sobre la marca de una clave de camara: la elige y salta a su instante
                selectedKey = hit;
                CinematicPlayer.seek(CinematicPlayer.cameraKeyInfo(hit).t());
                return true;
            }
            double actorKey = actorKeyTimeAt(mx, my);
            if (actorKey >= 0) {
                CinematicPlayer.seek(actorKey);
                return true;
            }
            if (timelineMode == 2) {
                int si = textMarkAt(mx, my, 0);
                if (si >= 0) {
                    selectedSub = si;
                    selectedAudio = -1;
                    CinematicPlayer.seek(CinematicPlayer.subtitleInfo(si).t());
                    return true;
                }
                int ai = textMarkAt(mx, my, 1);
                if (ai >= 0) {
                    selectedAudio = ai;
                    selectedSub = -1;
                    CinematicPlayer.seek(CinematicPlayer.audioInfo(ai).t());
                    return true;
                }
            }
            scrubbing = true;
            seekFromMouse(mx);
            return true;
        }
        lookDragging = true; // un clic coloca (si la herramienta esta activa); arrastrar gira la camara libre
        movedPastThreshold = false;
        pressX = mx;
        pressY = my;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (scrubbing) {
            seekFromMouse((int) event.x());
        } else if (lookDragging) {
            if (Math.abs(event.x() - pressX) > 4 || Math.abs(event.y() - pressY) > 4) movedPastThreshold = true;
            if (movedPastThreshold && CinematicPlayer.isFreeCam()) {
                CinematicPlayer.rotateFreeCam((float) (dx * LOOK_SENSITIVITY), (float) (dy * LOOK_SENSITIVITY));
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (lookDragging && !movedPastThreshold && timelineMode == 1 && placing && selectedActor != null) {
            if (!CinematicPlayer.isFreeCam()) {
                toast("Pasa a la vista libre para colocar actores");
            } else {
                Vec3 hit = pickGround((int) event.x(), (int) event.y());
                if (hit == null) {
                    toast("No se encontro el piso en ese punto");
                } else {
                    CinematicPlayer.addActorKey(selectedActor, CinematicPlayer.timeSeconds(), hit);
                    toast(String.format(Locale.ROOT, "%s colocado en t=%.1fs", selectedActor, CinematicPlayer.timeSeconds()));
                }
            }
        }
        scrubbing = false;
        lookDragging = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (pickingAnim) {
            int maxScroll = Math.max(0, animOptions.size() - pickerVisibleRows());
            animScroll = Math.max(0, Math.min(maxScroll, animScroll + (scrollY > 0 ? -2 : 2)));
            return true;
        }
        flySpeed = Math.max(0.5, Math.min(60.0, flySpeed * (scrollY > 0 ? 1.25 : 0.8)));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (pickingAnim) { pickingAnim = false; return true; }
            CinematicPlayer.stop();
            return true;
        }
        if (pickingAnim) return true;
        if (key == GLFW.GLFW_KEY_T) {
            timelineMode = (timelineMode + 1) % 3;
            return true;
        }
        if (key == GLFW.GLFW_KEY_K) {
            if (timelineMode != 0) {
                toast("Pasa a la linea de camara (tecla T) para agregar claves de camara");
                return true;
            }
            selectedKey = CinematicPlayer.addCameraKey(CinematicPlayer.timeSeconds());
            return true;
        }
        held.add(key);
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        held.remove(event.key());
        return true;
    }
}