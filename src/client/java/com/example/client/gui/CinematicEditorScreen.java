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
    private static final int PANEL_H_CAMERA = 82;  // alto de la linea de tiempo en modo camara
    private static final int PANEL_H_ACTORS = 114; // y en modo actores (cuatro filas de claves)
    private static final int PANEL_H_TEXT = 132;   // y en modo texto y sonido (regla de segundos + subtitulos + hasta 4 filas de audio)
    private static final int LANE_H = 15;          // alto de cada fila de bloques
    private static final int MAX_LANES = 4;        // filas de audio (los que se pisan se apilan)
    private static final int TEXT_TOP = 78;        // donde empieza el panel de subtitulos y audio
    private static final String[] MODE_NAMES = {"camara", "actores", "texto y sonido", "efectos"};
    private static final int TL_MARGIN = 100;    // espacio a los lados de la barra de tiempo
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
    private int timelineMode = 0;   // 0 = camara, 1 = actores, 2 = texto y sonido, 3 = efectos
    private int selectedFx = -1;
    private boolean fxPlacing = false;
    private int selectedSub = -1;
    private int selectedAudio = -1;
    // zona visible de la linea de texto y sonido (zoom con la rueda)
    private boolean viewFull = true;
    private double viewStart = 0, viewSpan = 0;
    // arrastre de bloques: 0 = nada, 1 = mover, 2 = recortar el inicio, 3 = recortar el final
    private int dragKind = 0;
    private boolean dragAudio = false, dragMoved = false;
    private int dragIndex = -1;
    private double dragGrab, dragT0, dragOffset0, dragLen0, dragEnd0, dragFile;
    // claves de actor elegidas (fila y tiempo) y arrastre de la barra de zoom / desplazamiento
    private int selRow = -1;
    private double selTime = 0;
    private int navDrag = 0;   // 1 = zoom, 2 = desplazamiento
    private int navGrab = 0;
    // anillos de giro de los huesos
    private static final boolean[] GIZMO_INVERT = {false, false, false};
    private static final int[] GIZMO_COLORS = {0xFFFF5555, 0xFF55E055, 0xFF5590FF};
    private int gizmoAxis = -1;
    private int gizmoHover = -1;
    private double gizmoLastAngle = 0;
    // grabacion de trayectoria
    private long recCountdownEnd = 0;
    private boolean wasRecording = false;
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

    private int panelTop() { return 30 + 3 * (BTN_H + 4) + 2; }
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
            list.add(new Btn("rec", CinematicPlayer.isRecording() ? "Detener grabacion"
                    : (recCountdownEnd > 0 ? "Cancelar cuenta atras" : "Grabar trayectoria"), SIDE_X, 30 + BTN_H + 4, SIDE_W, BTN_H));
            if (CinematicPlayer.canUndoRecording() && !CinematicPlayer.isRecording()) {
                list.add(new Btn("recundo", "Deshacer ultima grabacion", SIDE_X, 30 + 2 * (BTN_H + 4), SIDE_W, BTN_H));
            }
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
                    py += 22;
                    for (int k = 0; k < 3; k++) {
                        list.add(new Btn("p_inv" + k, "Invertir " + "XYZ".charAt(k) + (GIZMO_INVERT[k] ? " *" : ""), ax + 4 + k * 57, py, 55, 16));
                    }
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
        } else if (timelineMode == 3) {
            fxButtons(list);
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
            case "rec" -> {
                if (CinematicPlayer.isRecording()) {
                    CinematicPlayer.stopRecording();
                } else if (recCountdownEnd > 0) {
                    recCountdownEnd = 0;
                } else {
                    CinematicPlayer.setFreeCam(true);
                    CinematicPlayer.pausePlayback();
                    recCountdownEnd = System.currentTimeMillis() + 3000;
                }
            }
            case "recundo" -> {
                CinematicPlayer.undoRecording();
                selectedKey = -1;
                toast("Grabacion deshecha");
            }
            case "mode" -> timelineMode = (timelineMode + 1) % 4;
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
                else if (id.startsWith("f_")) onFxButton(id);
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
            case "k_ease" -> chooseEase();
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
            case "e_look" -> chooseEyeLook(t);
            case "e_lids" -> chooseEyeLids(t);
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
                    case "p_inv0" -> GIZMO_INVERT[0] = !GIZMO_INVERT[0];
                    case "p_inv1" -> GIZMO_INVERT[1] = !GIZMO_INVERT[1];
                    case "p_inv2" -> GIZMO_INVERT[2] = !GIZMO_INVERT[2];
                    case "p_bone" -> chooseBone();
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
            case "a_type" -> chooseActorType();
            case "a_slot" -> chooseActorSlot();
            case "a_skin" -> chooseActorSkin();
            case "a_model" -> chooseActorModel();
            case "a_hand" -> chooseActorHand();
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
        boolean sounds = title.startsWith("Audio");
        List<ChoiceScreen.Option> list = new ArrayList<>();
        for (String o : options) {
            String label = o.replace("enzoland-5-mod:", "");
            list.add(new ChoiceScreen.Option(o, label, sounds ? ChoiceIcons.sound(o) : null));
        }
        choose(title.replace(" (rueda: desplazar)", ""), list, null, action, sounds ? v -> CinematicPlayer.previewSound(v, 1.0f) : null,
                sounds ? 190 : 170, sounds ? 20 : 16, true);
    }

    private void choose(String title, List<ChoiceScreen.Option> options, String selected, java.util.function.Consumer<String> onPick,
                        java.util.function.Consumer<String> onPreview, int tileW, int tileH, boolean labels) {
        Minecraft.getInstance().setScreen(new ChoiceScreen(this, title, options, selected, onPick, onPreview, tileW, tileH, labels));
    }

    // ------------------------------------------------------------ selectores visuales
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1).replace('_', ' '); }

    private void chooseActorType() {
        String actor = selectedActor;
        CinematicPlayer.ActorInfo info = CinematicPlayer.actorInfo(actor);
        if (info == null) return;
        List<ChoiceScreen.Option> o = List.of(
                new ChoiceScreen.Option("npc", "NPC (skin propia)", ChoiceIcons.npcSkin("herrero")),
                new ChoiceScreen.Option("player", "Jugador real", ChoiceIcons.body(null, 3)));
        choose("Tipo de actor", o, info.type(), v -> {
            if (!v.equals(info.type())) CinematicPlayer.toggleActorType(actor);
        }, null, 120, 64, true);
    }

    private void chooseActorSlot() {
        String actor = selectedActor;
        CinematicPlayer.ActorInfo info = CinematicPlayer.actorInfo(actor);
        if (info == null) return;
        List<ChoiceScreen.Option> o = new ArrayList<>();
        for (int i = 1; i <= 10; i++) o.add(new ChoiceScreen.Option(String.valueOf(i), "Puesto " + i, ChoiceIcons.text(String.valueOf(i))));
        choose("Puesto del jugador (por orden alfabetico)", o, String.valueOf(info.slot()), v -> CinematicPlayer.setActorSlot(actor, Integer.parseInt(v)),
                null, 70, 46, true);
    }

    private void chooseActorSkin() {
        String actor = selectedActor;
        CinematicPlayer.ActorInfo info = CinematicPlayer.actorInfo(actor);
        if (info == null) return;
        List<ChoiceScreen.Option> o = new ArrayList<>();
        o.add(new ChoiceScreen.Option("", "Por defecto", ChoiceIcons.text("?")));
        for (String skin : CinematicPlayer.availableSkins()) o.add(new ChoiceScreen.Option(skin, skin, ChoiceIcons.npcSkin(skin)));
        String current = info.skin() == null ? "" : info.skin().replace("enzoland-5-mod:npc/", "");
        choose("Skin del NPC", o, current, v -> CinematicPlayer.setActorSkin(actor, v), null, 74, 64, true);
    }

    private void chooseActorModel() {
        String actor = selectedActor;
        CinematicPlayer.ActorInfo info = CinematicPlayer.actorInfo(actor);
        if (info == null) return;
        List<ChoiceScreen.Option> o = List.of(
                new ChoiceScreen.Option("slim", "Brazos finos (slim)", ChoiceIcons.body(null, 3)),
                new ChoiceScreen.Option("wide", "Brazos anchos (wide)", ChoiceIcons.body(null, 4)));
        choose("Modelo del cuerpo", o, info.model(), v -> CinematicPlayer.setActorModel(actor, v), null, 130, 80, true);
    }

    private void chooseActorHand() {
        String actor = selectedActor;
        CinematicPlayer.ActorInfo info = CinematicPlayer.actorInfo(actor);
        if (info == null) return;
        choose("Item en la mano", ChoiceIcons.itemOptions(), info.mainHand() == null ? "" : info.mainHand(),
                v -> CinematicPlayer.setActorHand(actor, v), null, 28, 28, false);
    }

    private void chooseEase() {
        if (selectedKey < 0) return;
        CinematicPlayer.KeyInfo info = CinematicPlayer.cameraKeyInfo(selectedKey);
        if (info == null) return;
        List<ChoiceScreen.Option> o = List.of(
                new ChoiceScreen.Option("linear", "Lineal (velocidad constante)", ChoiceIcons.ease("linear")),
                new ChoiceScreen.Option("smooth", "Suave (arranca y frena)", ChoiceIcons.ease("smooth")),
                new ChoiceScreen.Option("in", "Acelera (arranca lento)", ChoiceIcons.ease("in")),
                new ChoiceScreen.Option("out", "Frena (llega lento)", ChoiceIcons.ease("out")));
        choose("Suavizado hacia la siguiente clave", o, info.ease(), v -> selectedKey = CinematicPlayer.setKeyEase(selectedKey, v),
                null, 150, 84, true);
    }

    private void chooseEyeLook(double t) {
        String actor = selectedActor;
        String[] state = CinematicPlayer.eyeState(actor, t);
        String[][] looks = {{"front", "Al frente"}, {"left", "Izquierda"}, {"right", "Derecha"}, {"up", "Arriba"}, {"down", "Abajo"}, {"camera", "A la camara"}};
        List<ChoiceScreen.Option> o = new ArrayList<>();
        for (String[] l : looks) o.add(new ChoiceScreen.Option(l[0], l[1], ChoiceIcons.eye(l[0], "open")));
        choose("Hacia donde miran los ojos", o, state[0], v -> CinematicPlayer.setEyeLook(actor, t, v), null, 90, 56, true);
    }

    private void chooseEyeLids(double t) {
        String actor = selectedActor;
        String[] state = CinematicPlayer.eyeState(actor, t);
        String[][] lids = {{"open", "Abiertos"}, {"half", "Entornados"}, {"closed", "Cerrados"}};
        List<ChoiceScreen.Option> o = new ArrayList<>();
        for (String[] l : lids) o.add(new ChoiceScreen.Option(l[0], l[1], ChoiceIcons.eye("front", l[0])));
        choose("Parpados", o, state[1], v -> CinematicPlayer.setEyeLids(actor, t, v), null, 90, 56, true);
    }

    private void chooseBone() {
        List<ChoiceScreen.Option> o = new ArrayList<>();
        for (String bone : CinematicPlayer.POSE_BONES) o.add(new ChoiceScreen.Option(bone, cap(bone), ChoiceIcons.body(bone, 3)));
        choose("Hueso", o, CinematicPlayer.POSE_BONES[poseBoneIndex], v -> {
            for (int i = 0; i < CinematicPlayer.POSE_BONES.length; i++) if (CinematicPlayer.POSE_BONES[i].equals(v)) poseBoneIndex = i;
        }, null, 84, 84, true);
    }

    private void chooseFx(String field) {
        CinematicPlayer.FxInfo f = selectedFx >= 0 ? CinematicPlayer.fxInfo(selectedFx) : null;
        if (f == null) return;
        List<ChoiceScreen.Option> o = new ArrayList<>();
        String selected = "";
        String title = "";
        int tw = 84, th = 70;
        boolean labels = true;
        switch (field) {
            case "kind" -> {
                title = "Tipo de efecto";
                selected = f.kind();
                for (String k : CinematicPlayer.FX_KINDS) o.add(new ChoiceScreen.Option(k, fxKindLabel(k), ChoiceIcons.fxKind(k)));
            }
            case "shape" -> {
                title = "Forma de las particulas";
                selected = f.shape();
                for (String sh : CinematicPlayer.FX_SHAPES) o.add(new ChoiceScreen.Option(sh, cap(sh), ChoiceIcons.shape(sh)));
                tw = 90;
                th = 90;
            }
            case "particle" -> {
                title = "Particula";
                selected = f.particle();
                for (String pa : CinematicPlayer.FX_PARTICLES) o.add(new ChoiceScreen.Option(pa, cap(pa), ChoiceIcons.particle(pa)));
                tw = 78;
                th = 70;
            }
            case "color" -> {
                title = "Color";
                selected = String.valueOf(f.color());
                for (int c : CinematicPlayer.FX_PALETTE) o.add(new ChoiceScreen.Option(String.valueOf(c), String.format("#%06X", c), ChoiceIcons.color(c)));
                tw = 32;
                th = 32;
                labels = false;
            }
            case "actor" -> {
                title = "Pegar el efecto a un actor";
                selected = f.actor() == null ? "" : f.actor();
                o.add(new ChoiceScreen.Option("", "Ninguno (queda en el piso)", ChoiceIcons.text("-")));
                for (String id : CinematicPlayer.actorIdsSorted()) o.add(new ChoiceScreen.Option(id, id, ChoiceIcons.actorFace(id)));
                tw = 84;
                th = 70;
            }
            default -> {
                title = "Hueso al que sigue";
                selected = f.bone() == null ? "" : f.bone();
                o.add(new ChoiceScreen.Option("", "Ninguno (los pies)", ChoiceIcons.text("-")));
                for (String bone : CinematicPlayer.POSE_BONES) o.add(new ChoiceScreen.Option(bone, cap(bone), ChoiceIcons.body(bone, 3)));
                tw = 84;
                th = 84;
            }
        }
        choose(title, o, selected, v -> selectedFx = CinematicPlayer.setFxChoice(selectedFx, field, v), null, tw, th, labels);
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
            list.add(new Btn("u_cut", "Cortar en el cursor (X)", SIDE_X + 4, y, SIDE_W - 8, 16));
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
            case "u_cut" -> cutSelectedAudio();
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
        int bottom = sub != null ? y0 + 2 * ROW_H + 28 + 3 * 20 : y0 + 6 * ROW_H + 26 + 3 * 20;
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
            g.drawString(font, shortName(audio.sound().replace("enzoland-5-mod:", ""), 17)
                            + (audio.offset() > 0 ? String.format(Locale.ROOT, " (desde %.1fs)", audio.offset()) : ""),
                    SIDE_X + 4, y0 + 6 * ROW_H + 2, 0xFFCCCCCC, true);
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
        } else if (timelineMode == 3) {
            renderFxPanel(g);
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
        if (timelineMode == 3 && fxPlacing && selectedFx >= 0) {
            String hint = "Clic en el piso para colocar el efecto";
            g.drawString(font, hint, (width - font.width(hint)) / 2, 30, 0xFF9FE870, true);
        }
        if (System.currentTimeMillis() < toastUntil) {
            g.drawString(font, toast, (width - font.width(toast)) / 2, 44, 0xFFFFD27F, true);
        }

        renderGizmo(g, mouseX, mouseY);
        renderRecordingOverlay(g);
        renderTimeline(g, mouseX, mouseY);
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
    private int panelH() { return (timelineMode == 1 || timelineMode == 3) ? PANEL_H_ACTORS : (timelineMode == 2 ? PANEL_H_TEXT : PANEL_H_CAMERA); }
    private int tlY() { return height - panelH() + 22; }

    private int laneY(int row) { return textRulerY() + 18 + row * (LANE_H + 2); }
    private int navY() { return height - 14; }

    private int lanesBottomFor() {
        return switch (timelineMode) {
            case 0 -> laneY(1) + LANE_H;
            case 1, 3 -> laneY(3) + LANE_H;
            default -> lanesBottom();
        };
    }

    private void drawDiamond(GuiGraphics g, int cx, int cy, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int w = r - Math.abs(dy);
            g.fill(cx - w, cy + dy, cx + w + 1, cy + dy + 1, color);
        }
    }

    private void renderTimeline(GuiGraphics g, int mouseX, int mouseY) {
        int top = height - panelH();
        g.fill(0, top, width, height, 0xB0000000);

        String help = timelineMode == 3
                ? "Arrastra un efecto para moverlo | arrastra sus bordes para cambiar su duracion | Supr = borrar | rueda = zoom | T = cambiar de linea"
                : timelineMode == 2
                ? "Rueda = zoom | Mayus + rueda = mover la vista | arrastrar un bloque = mover | arrastrar sus bordes = recortar | X = cortar | Supr = borrar"
                : (timelineMode == 1 ? "Arrastra las claves para moverlas en el tiempo | Supr = borrar la clave elegida | rueda sobre la linea = zoom | T = cambiar de linea"
                : "Arrastra las claves de camara para moverlas | Supr = borrar | rueda sobre la linea = zoom | T = cambiar de linea");
        if (timelineMode < 2 && !CinematicPlayer.isFreeCam()) help = "Vista de escena: asi se ve la cinematica final | " + help;
        g.drawString(font, help, 6, top - 12, 0xFFCCCCCC, true);

        clampView();
        double dur = Math.max(0.001, CinematicPlayer.duration());
        double t = CinematicPlayer.timeSeconds();
        if (!viewFull && !CinematicPlayer.isPaused() && (t < viewStart || t > viewStart + viewSpan)) {
            viewStart = Math.max(0.0, Math.min(dur - viewSpan, t - viewSpan * 0.1)); // sigue el cursor al reproducir con zoom
        }
        int bottom = lanesBottomFor();
        renderRuler(g, bottom);
        if (timelineMode == 0) renderCameraLanes(g);
        else if (timelineMode == 1) renderActorLanes(g);
        else if (timelineMode == 3) renderFxLanes(g);
        else renderTextLanes(g);

        int ry = textRulerY();
        int px = timeToX(t);
        if (px >= tlX0() && px <= tlX1()) {
            g.fill(px, ry, px + 1, bottom, 0xFFFFFFFF);
            g.fill(px - 3, ry, px + 4, ry + 3, 0xFFFFFFFF);
        }
        g.drawString(font, format(t), 6, ry + 2, 0xFFFFFFFF, true);
        g.drawString(font, format(dur), tlX1() + 8, ry + 2, 0xFFAAAAAA, true);
        renderNavigator(g);
    }

    /** Regla de segundos (se adapta al zoom: llega hasta centesimas). */
    private void renderRuler(GuiGraphics g, int bottom) {
        int x0 = tlX0(), x1 = tlX1(), w = x1 - x0;
        int ry = textRulerY();
        g.fill(x0, ry, x1, ry + 12, 0xFF202020);
        double pxPerSec = w / viewSpan;
        double[] majors = {0.01, 0.02, 0.05, 0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600};
        int[] minorDivs = {2, 4, 5, 5, 4, 5, 5, 4, 5, 5, 3, 6, 6, 4, 5, 5};
        int mi = majors.length - 1;
        for (int k = 0; k < majors.length; k++) {
            if (majors[k] * pxPerSec >= 60) { mi = k; break; }
        }
        double major = majors[mi];
        double minor = major / minorDivs[mi];
        long first = (long) Math.floor(viewStart / minor);
        for (long n = Math.max(0, first); n * minor <= viewStart + viewSpan + 1e-9; n++) {
            double sec = n * minor;
            int sx = timeToX(sec);
            if (sx < x0 || sx > x1) continue;
            boolean isMajor = n % minorDivs[mi] == 0;
            g.fill(sx, ry + (isMajor ? 2 : 7), sx + 1, ry + 12, isMajor ? 0xFFCCCCCC : 0xFF777777);
            if (isMajor) {
                g.fill(sx, ry + 12, sx + 1, bottom, 0x28FFFFFF);
                g.drawString(font, rulerLabel(sec, major), sx + 3, ry + 2, 0xFFAAAAAA, false);
            }
        }
    }

    private void renderCameraLanes(GuiGraphics g) {
        int x0 = tlX0(), x1 = tlX1();
        int y = laneY(0);
        g.fill(x0, y, x1, y + LANE_H, 0x30FFFFFF);
        g.drawString(font, "Camara", 6, y + 4, 0xFFAAAAAA, true);
        List<Double> keyTimes = CinematicPlayer.cameraKeyTimes();
        int prevX = Integer.MIN_VALUE;
        for (int i = 0; i < keyTimes.size(); i++) {
            int kx = timeToX(keyTimes.get(i));
            if (prevX != Integer.MIN_VALUE) g.fill(Math.max(x0, prevX), y + 7, Math.min(x1, kx), y + 8, 0xFF806A3A);
            prevX = kx;
        }
        for (int i = 0; i < keyTimes.size(); i++) {
            int kx = timeToX(keyTimes.get(i));
            if (kx < x0 - 6 || kx > x1 + 6) continue;
            CinematicPlayer.KeyInfo info = CinematicPlayer.cameraKeyInfo(i);
            if (i == selectedKey) drawDiamond(g, kx, y + 7, 7, 0xFFFFFFFF);
            else if (info != null && info.cut()) drawDiamond(g, kx, y + 7, 6, 0xFFFF5555);
            drawDiamond(g, kx, y + 7, 5, 0xFFFFD27F);
        }
        // referencia: subtitulos, animaciones y audios, como marcas chicas
        int y2 = laneY(1);
        g.fill(x0, y2, x1, y2 + LANE_H, 0x18FFFFFF);
        g.drawString(font, "Referencia", 6, y2 + 4, 0xFF888888, true);
        for (double k : CinematicPlayer.subtitleTimes()) {
            int kx = timeToX(k);
            if (kx >= x0 && kx <= x1) g.fill(kx - 1, y2 + 2, kx + 2, y2 + 6, 0xFF7FC8FF);
        }
        for (double k : CinematicPlayer.eventTimes()) {
            int kx = timeToX(k);
            if (kx >= x0 && kx <= x1) g.fill(kx - 1, y2 + 5, kx + 2, y2 + 9, 0xFFFF7F7F);
        }
        for (double k : CinematicPlayer.audioTimes()) {
            int kx = timeToX(k);
            if (kx >= x0 && kx <= x1) g.fill(kx - 1, y2 + 8, kx + 2, y2 + 12, 0xFFFFB347);
        }
    }

    private void renderActorLanes(GuiGraphics g) {
        int x0 = tlX0(), x1 = tlX1();
        String[] names = {"Posicion", "Pose", "Animaciones", "Ojos"};
        int[] colors = {0xFF9FE870, 0xFFC08FFF, 0xFFFF7F7F, 0xFFFFE066};
        List<List<Double>> rows = actorRows();
        for (int r = 0; r < 4; r++) {
            int y = laneY(r);
            g.fill(x0, y, x1, y + LANE_H, 0x30FFFFFF);
            g.drawString(font, names[r], 6, y + 4, 0xFFAAAAAA, true);
            for (double k : rows.get(r)) {
                int kx = timeToX(k);
                if (kx < x0 - 6 || kx > x1 + 6) continue;
                if (selRow == r && Math.abs(selTime - k) < 0.006) drawDiamond(g, kx, y + 7, 7, 0xFFFFFFFF);
                drawDiamond(g, kx, y + 7, 5, colors[r]);
            }
        }
        if (selectedActor == null) {
            g.drawString(font, "Elegi un actor para ver sus claves", x0 + 6, laneY(0) + 4, 0xFFAAAAAA, true);
        }
        for (double k : CinematicPlayer.cameraKeyTimes()) { // claves de camara, tenues, solo de referencia
            int kx = timeToX(k);
            if (kx >= x0 && kx <= x1) g.fill(kx - 1, textRulerY() + 13, kx + 2, textRulerY() + 17, 0xA0FFD27F);
        }
    }

    // ---- barra de zoom y barra de desplazamiento
    private int zoomX0() { return 40; }
    private int zoomX1() { return tlX0() - 8; }

    private double zoomU() {
        double dur = Math.max(0.001, CinematicPlayer.duration());
        double min = Math.min(0.05, dur);
        if (dur <= min + 1e-9 || viewSpan >= dur - 1e-9) return 0;
        return Math.max(0, Math.min(1, Math.log(viewSpan / dur) / Math.log(min / dur)));
    }

    private void renderNavigator(GuiGraphics g) {
        int y = navY();
        int x0 = tlX0(), x1 = tlX1(), w = x1 - x0;
        double dur = Math.max(0.001, CinematicPlayer.duration());
        g.drawString(font, "Zoom", 6, y + 1, 0xFFAAAAAA, false);
        g.fill(zoomX0(), y + 4, zoomX1(), y + 6, 0xFF505050);
        int kx = zoomX0() + (int) Math.round(zoomU() * (zoomX1() - zoomX0()));
        g.fill(kx - 2, y, kx + 3, y + 10, 0xFFFFFFFF);

        g.fill(x0, y + 1, x1, y + 9, 0xFF303030);
        int thumbW = Math.max(14, (int) Math.round(viewSpan / dur * w));
        int thumb0 = x0 + (int) Math.round(viewStart / dur * w);
        thumb0 = Math.max(x0, Math.min(thumb0, x1 - thumbW));
        g.fill(thumb0, y + 1, thumb0 + thumbW, y + 9, viewFull ? 0xFF505860 : 0xFF6FA8FF);
        g.drawString(font, String.format(Locale.ROOT, "%.2fs visibles", viewSpan), x1 + 8, y + 1, 0xFFAAAAAA, false);
    }

    private boolean navClick(int mx, int my) {
        int y = navY();
        if (my < y - 3 || my > y + 12) return false;
        if (mx >= zoomX0() - 4 && mx <= zoomX1() + 4) {
            navDrag = 1;
            setZoomFromX(mx);
            return true;
        }
        if (mx >= tlX0() && mx <= tlX1()) {
            clampView();
            double dur = Math.max(0.001, CinematicPlayer.duration());
            int w = tlX1() - tlX0();
            int thumbW = Math.max(14, (int) Math.round(viewSpan / dur * w));
            int thumb0 = Math.max(tlX0(), Math.min(tlX0() + (int) Math.round(viewStart / dur * w), tlX1() - thumbW));
            if (mx >= thumb0 && mx <= thumb0 + thumbW) navGrab = mx - thumb0;
            else { navGrab = thumbW / 2; panToX(mx); }
            navDrag = 2;
            return true;
        }
        return false;
    }

    private void navDragTo(int mx) {
        if (navDrag == 1) setZoomFromX(mx);
        else if (navDrag == 2) panToX(mx);
    }

    private void panToX(int mx) {
        double dur = Math.max(0.001, CinematicPlayer.duration());
        int w = tlX1() - tlX0();
        viewFull = false;
        viewStart = (mx - navGrab - tlX0()) / (double) w * dur;
        clampView();
    }

    private void setZoomFromX(int mx) {
        double dur = Math.max(0.001, CinematicPlayer.duration());
        double u = Math.max(0.0, Math.min(1.0, (mx - zoomX0()) / (double) (zoomX1() - zoomX0())));
        double min = Math.min(0.05, dur);
        double newSpan = dur * Math.pow(min / dur, u);
        double center = viewStart + viewSpan / 2.0;
        viewSpan = newSpan;
        viewStart = center - newSpan / 2.0;
        viewFull = newSpan >= dur - 1e-6;
        clampView();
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

    // ------------------------------------------------------------ anillos de giro de los huesos
    private boolean gizmoAvailable() {
        return timelineMode == 1 && actorTab == 1 && selectedActor != null && CinematicPlayer.isFreeCam() && !pickingAnim;
    }

    /** Proyecta un punto del mundo a la pantalla con la camara libre: {x, y, profundidad} o null si queda detras. */
    private double[] project(Vec3 p) {
        if (p == null) return null;
        Minecraft mc = Minecraft.getInstance();
        double tan = Math.tan(Math.toRadians((double) mc.options.fov().get()) / 2.0);
        double aspect = (double) width / (double) height;
        double yaw = Math.toRadians(CinematicPlayer.freeYaw());
        double pitch = Math.toRadians(CinematicPlayer.freePitch());
        Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3 up = right.cross(forward);
        Vec3 rel = p.subtract(CinematicPlayer.cameraPosition());
        double z = rel.dot(forward);
        if (z < 0.05) return null;
        double sx = width / 2.0 + (rel.dot(right) / z) / (tan * aspect) * (width / 2.0);
        double sy = height / 2.0 - (rel.dot(up) / z) / tan * (height / 2.0);
        return new double[]{sx, sy, z};
    }

    private Vec3 cameraForward() {
        double yaw = Math.toRadians(CinematicPlayer.freeYaw());
        double pitch = Math.toRadians(CinematicPlayer.freePitch());
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    /** Ejes del actor en el mundo: X (hacia su izquierda), Y (arriba) y Z (hacia adelante). */
    private Vec3[] actorAxes() {
        double yaw = Math.toRadians(CinematicPlayer.actorYawDegrees(selectedActor));
        return new Vec3[]{new Vec3(Math.cos(yaw), 0, Math.sin(yaw)), new Vec3(0, 1, 0), new Vec3(-Math.sin(yaw), 0, Math.cos(yaw))};
    }

    private List<double[]> ringPoints(int axis, Vec3 center, double radius) {
        Vec3[] ax = actorAxes();
        Vec3 u = axis == 0 ? ax[1] : (axis == 1 ? ax[2] : ax[0]);
        Vec3 v = axis == 0 ? ax[2] : (axis == 1 ? ax[0] : ax[1]);
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i <= 48; i++) {
            double a = Math.PI * 2.0 * i / 48.0;
            Vec3 p = center.add(u.scale(Math.cos(a) * radius)).add(v.scale(Math.sin(a) * radius));
            points.add(project(p));
        }
        return points;
    }

    private double ringRadius() { return 0.45 * Math.max(0.3, CinematicPlayer.actorScale(selectedActor)); }

    private static double distToSegment(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double u = len2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
        double cx = ax + dx * u, cy = ay + dy * u;
        return Math.hypot(px - cx, py - cy);
    }

    /** Anillo del hueso elegido que esta bajo el mouse (0 = X, 1 = Y, 2 = Z) o -1. */
    private int ringAt(int mx, int my) {
        Vec3 center = CinematicPlayer.actorBonePivot(selectedActor, CinematicPlayer.POSE_BONES[poseBoneIndex]);
        if (center == null) return -1;
        int best = -1;
        double bestDist = 7;
        for (int k = 0; k < 3; k++) {
            List<double[]> pts = ringPoints(k, center, ringRadius());
            for (int i = 0; i + 1 < pts.size(); i++) {
                double[] a = pts.get(i), b = pts.get(i + 1);
                if (a == null || b == null) continue;
                double d = distToSegment(mx, my, a[0], a[1], b[0], b[1]);
                if (d < bestDist) { bestDist = d; best = k; }
            }
        }
        return best;
    }

    private int boneMarkerAt(int mx, int my) {
        int best = -1;
        double bestDist = 8;
        for (int i = 0; i < CinematicPlayer.POSE_BONES.length; i++) {
            double[] c = project(CinematicPlayer.actorBonePivot(selectedActor, CinematicPlayer.POSE_BONES[i]));
            if (c == null) continue;
            double d = Math.hypot(mx - c[0], my - c[1]);
            if (d < bestDist) { bestDist = d; best = i; }
        }
        return best;
    }

    private void drawLine(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        int steps = (int) Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            int x = (int) Math.round(x0 + (x1 - x0) * i / steps), y = (int) Math.round(y0 + (y1 - y0) * i / steps);
            g.fill(x, y, x + 2, y + 2, color);
        }
    }

    private void renderGizmo(GuiGraphics g, int mouseX, int mouseY) {
        gizmoHover = -1;
        if (timelineMode == 1 && actorTab == 1 && selectedActor != null && !CinematicPlayer.isFreeCam()) {
            String hint = "Pasa a la vista libre para mover los huesos con los anillos";
            g.drawString(font, hint, (width - font.width(hint)) / 2, 30, 0xFFFFD27F, true);
        }
        if (!gizmoAvailable()) return;
        String bone = CinematicPlayer.POSE_BONES[poseBoneIndex];
        Vec3 center = CinematicPlayer.actorBonePivot(selectedActor, bone);
        if (center == null) return;
        if (gizmoAxis < 0 && !overTimeline(mouseX, mouseY)) gizmoHover = ringAt(mouseX, mouseY);
        for (int k = 0; k < 3; k++) {
            List<double[]> pts = ringPoints(k, center, ringRadius());
            int color = (k == gizmoAxis || (gizmoAxis < 0 && k == gizmoHover)) ? 0xFFFFFF55 : GIZMO_COLORS[k];
            for (int i = 0; i + 1 < pts.size(); i++) {
                double[] a = pts.get(i), b = pts.get(i + 1);
                if (a != null && b != null) drawLine(g, a[0], a[1], b[0], b[1], color);
            }
        }
        for (int i = 0; i < CinematicPlayer.POSE_BONES.length; i++) {
            double[] c = project(CinematicPlayer.actorBonePivot(selectedActor, CinematicPlayer.POSE_BONES[i]));
            if (c == null) continue;
            int cx = (int) Math.round(c[0]), cy = (int) Math.round(c[1]);
            boolean selected = i == poseBoneIndex;
            g.fill(cx - 4, cy - 4, cx + 5, cy + 5, 0xFF000000);
            g.fill(cx - 3, cy - 3, cx + 4, cy + 4, selected ? 0xFFFFE066 : 0xFFE0E0E0);
            if (selected || Math.hypot(mouseX - c[0], mouseY - c[1]) < 9) {
                g.drawString(font, CinematicPlayer.POSE_BONES[i], cx + 8, cy - 4, 0xFFFFFFFF, true);
            }
        }
        float[] v = CinematicPlayer.poseValueAt(selectedActor, bone, CinematicPlayer.timeSeconds());
        String info = String.format(Locale.ROOT, "%s  X %.0f  Y %.0f  Z %.0f  (arrastra un anillo para girar; cada cambio crea una clave en el cursor)",
                bone, v[0], v[1], v[2]);
        g.drawString(font, info, (width - font.width(info)) / 2, 30, 0xFFFFFFFF, true);
    }

    private void gizmoDrag(int mx, int my) {
        String bone = CinematicPlayer.POSE_BONES[poseBoneIndex];
        Vec3 center = CinematicPlayer.actorBonePivot(selectedActor, bone);
        double[] c = project(center);
        if (c == null) return;
        double angle = Math.atan2(my - c[1], mx - c[0]);
        double d = angle - gizmoLastAngle;
        while (d > Math.PI) d -= Math.PI * 2;
        while (d < -Math.PI) d += Math.PI * 2;
        gizmoLastAngle = angle;
        double counterClockwise = -Math.toDegrees(d); // sentido antihorario visto en pantalla
        Vec3 axis = actorAxes()[gizmoAxis];
        double degrees = axis.dot(cameraForward()) < 0 ? counterClockwise : -counterClockwise;
        if (GIZMO_INVERT[gizmoAxis]) degrees = -degrees;
        CinematicPlayer.nudgePose(selectedActor, bone, CinematicPlayer.timeSeconds(), gizmoAxis, (float) degrees);
    }

    // ------------------------------------------------------------ grabar la trayectoria de la camara
    private void renderRecordingOverlay(GuiGraphics g) {
        if (recCountdownEnd > 0) {
            long left = recCountdownEnd - System.currentTimeMillis();
            if (left <= 0) {
                recCountdownEnd = 0;
                CinematicPlayer.startRecording();
            } else {
                String text = "Grabando en " + (left / 1000 + 1) + "...  (muevete con WASD y el mouse)";
                g.drawString(font, text, (width - font.width(text)) / 2, height / 2 - 30, 0xFFFFE066, true);
            }
        }
        boolean rec = CinematicPlayer.isRecording();
        if (rec) {
            String text = "REC  " + format(CinematicPlayer.recordingSeconds());
            int tx = (width - font.width(text)) / 2;
            g.fill(tx - 14, 16, tx - 6, 24, 0xFFFF3030);
            g.drawString(font, text, tx, 16, 0xFFFF8080, true);
        }
        if (wasRecording && !rec) {
            int n = CinematicPlayer.lastRecordedKeys();
            toast(n > 0 ? "Trayectoria grabada: " + n + " claves de camara" : "No se grabo nada");
            selectedKey = -1;
        }
        wasRecording = rec;
    }

    // ------------------------------------------------------------ efectos
    private static final int FX_ROW = 18;

    private static String fxKindLabel(String kind) {
        return switch (kind) {
            case "flash" -> "Destello";
            case "shake" -> "Sacudida";
            default -> "Particulas";
        };
    }

    private static int fxColor(String kind) {
        return switch (kind) {
            case "flash" -> 0xFFE6E6A0;
            case "shake" -> 0xFFFF6B6B;
            default -> 0xFFFF9F5A;
        };
    }

    /** Filas del panel de efectos: {id, texto, tipo} con tipo "n" (- y +) o "c" (< y >). */
    private List<String[]> fxRows(CinematicPlayer.FxInfo f) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"t", String.format(Locale.ROOT, "Tiempo %.2fs", f.t()), "n"});
        rows.add(new String[]{"d", String.format(Locale.ROOT, "Duracion %.2fs", f.duration()), "n"});
        rows.add(new String[]{"kind", fxKindLabel(f.kind()), "c"});
        if (f.kind().equals("particles")) {
            rows.add(new String[]{"shape", "Forma: " + f.shape(), "c"});
            rows.add(new String[]{"particle", "Part.: " + f.particle(), "c"});
            if (f.particle().equals("dust")) {
                rows.add(new String[]{"color", "Color", "c"});
                rows.add(new String[]{"size", String.format(Locale.ROOT, "Tamano %.2f", f.size()), "n"});
            }
            rows.add(new String[]{"radius", String.format(Locale.ROOT, "Radio %.2f", f.radius()), "n"});
            rows.add(new String[]{"height", String.format(Locale.ROOT, "Altura %.2f", f.height()), "n"});
            rows.add(new String[]{"rate", String.format(Locale.ROOT, "Cant. %.0f/s", f.rate()), "n"});
            rows.add(new String[]{"speed", String.format(Locale.ROOT, "Veloc. %.1f", f.speed()), "n"});
            rows.add(new String[]{"actor", "Actor: " + (f.actor() == null ? "ninguno" : f.actor()), "c"});
            if (f.actor() != null) rows.add(new String[]{"bone", "Hueso: " + (f.bone() == null ? "ninguno" : f.bone()), "c"});
        } else if (f.kind().equals("flash")) {
            rows.add(new String[]{"color", "Color", "c"});
            rows.add(new String[]{"intensity", String.format(Locale.ROOT, "Intens. %.2f", f.intensity()), "n"});
        } else {
            rows.add(new String[]{"intensity", String.format(Locale.ROOT, "Fuerza %.2f", f.intensity()), "n"});
        }
        return rows;
    }

    private void fxButtons(List<Btn> list) {
        list.add(new Btn("f_add", "+ Efecto aqui", SIDE_X, 30, SIDE_W, BTN_H));
        CinematicPlayer.FxInfo f = selectedFx >= 0 ? CinematicPlayer.fxInfo(selectedFx) : null;
        if (f == null) return;
        int bx = SIDE_X + 96;
        int y = TEXT_TOP + 16;
        for (String[] row : fxRows(f)) {
            boolean number = row[2].equals("n");
            list.add(new Btn("f_" + row[0] + (number ? "-" : "<"), number ? "-" : "<", bx, y, 18, 16));
            list.add(new Btn("f_" + row[0] + (number ? "+" : ">"), number ? "+" : ">", bx + 22, y, 18, 16));
            y += FX_ROW;
        }
        y += 4;
        if (f.kind().equals("particles")) {
            list.add(new Btn("f_place", fxPlacing ? "Haz clic en el piso..." : "Colocar en el piso (clic)", SIDE_X + 4, y, SIDE_W - 8, 16));
            y += 20;
        }
        list.add(new Btn("f_test", "Probar efecto", SIDE_X + 4, y, SIDE_W - 8, 16));
        y += 20;
        list.add(new Btn("f_del", "Borrar efecto", SIDE_X + 4, y, SIDE_W - 8, 16));
    }

    private void renderFxPanel(GuiGraphics g) {
        CinematicPlayer.FxInfo f = selectedFx >= 0 ? CinematicPlayer.fxInfo(selectedFx) : null;
        if (f == null) {
            g.drawString(font, "Elegi un efecto de la linea", SIDE_X + 4, TEXT_TOP + 4, 0xFFAAAAAA, true);
            g.drawString(font, "o agrega uno con el boton", SIDE_X + 4, TEXT_TOP + 16, 0xFFAAAAAA, true);
            return;
        }
        List<String[]> rows = fxRows(f);
        int y0 = TEXT_TOP + 16;
        int bottom = y0 + rows.size() * FX_ROW + 4 + (f.kind().equals("particles") ? 20 : 0) + 40 + 4;
        g.fill(SIDE_X, TEXT_TOP, SIDE_X + SIDE_W, bottom, 0xB0000000);
        g.drawString(font, String.format(Locale.ROOT, "Efecto %d de %d", selectedFx + 1, CinematicPlayer.fxCount()),
                SIDE_X + 4, TEXT_TOP + 4, 0xFFFF9F5A, true);
        int y = y0;
        for (String[] row : rows) {
            g.drawString(font, fit(row[1], 88), SIDE_X + 4, y + 4, 0xFFFFFFFF, true);
            if (row[0].equals("color")) {
                g.fill(SIDE_X + 66, y + 3, SIDE_X + 82, y + 15, 0xFF000000);
                g.fill(SIDE_X + 67, y + 4, SIDE_X + 81, y + 14, 0xFF000000 | f.color());
            }
            y += FX_ROW;
        }
    }

    private void onFxButton(String id) {
        switch (id) {
            case "f_add" -> {
                Vec3 pos = null;
                if (selectedActor == null) {
                    if (CinematicPlayer.isFreeCam()) pos = pickGround(width / 2, height / 2);
                    if (pos == null) pos = CinematicPlayer.cameraPosition().add(cameraForward().scale(4.0));
                }
                selectedFx = CinematicPlayer.addFx(CinematicPlayer.timeSeconds(), pos, selectedActor);
                toast(selectedActor != null ? "Efecto pegado a " + selectedActor : "Efecto agregado: usa \"Colocar en el piso\" para moverlo");
            }
            case "f_place" -> fxPlacing = !fxPlacing;
            case "f_test" -> {
                if (selectedFx >= 0) CinematicPlayer.previewFx(selectedFx);
            }
            case "f_del" -> {
                CinematicPlayer.deleteFx(selectedFx);
                selectedFx = -1;
                fxPlacing = false;
            }
            default -> {
                if (selectedFx < 0) return;
                String body = id.substring(2);
                char op = body.charAt(body.length() - 1);
                String field = body.substring(0, body.length() - 1);
                int sign = (op == '+' || op == '>') ? 1 : -1;
                switch (field) {
                    case "kind", "shape", "particle", "color", "actor", "bone" -> chooseFx(field);
                    case "t" -> selectedFx = CinematicPlayer.adjustFx(selectedFx, "t", 0.05 * sign);
                    case "d" -> selectedFx = CinematicPlayer.adjustFx(selectedFx, "d", 0.25 * sign);
                    case "radius", "height", "size" -> selectedFx = CinematicPlayer.adjustFx(selectedFx, field, 0.25 * sign);
                    case "rate" -> selectedFx = CinematicPlayer.adjustFx(selectedFx, "rate", 5.0 * sign);
                    case "speed", "intensity" -> selectedFx = CinematicPlayer.adjustFx(selectedFx, field, 0.1 * sign);
                    default -> { }
                }
            }
        }
    }

    private int[] fxLanes() {
        int n = CinematicPlayer.fxCount();
        int[] lanes = new int[n];
        double[] laneEnd = new double[MAX_LANES];
        for (int i = 0; i < n; i++) {
            CinematicPlayer.FxInfo f = CinematicPlayer.fxInfo(i);
            int lane = MAX_LANES - 1;
            for (int l = 0; l < MAX_LANES; l++) {
                if (laneEnd[l] <= f.t() + 1e-6) { lane = l; break; }
            }
            lanes[i] = lane;
            laneEnd[lane] = Math.max(laneEnd[lane], f.t() + f.duration());
        }
        return lanes;
    }

    private void renderFxLanes(GuiGraphics g) {
        int x0 = tlX0(), x1 = tlX1();
        double pxPerSec = (x1 - x0) / viewSpan;
        for (int l = 0; l < MAX_LANES; l++) g.fill(x0, laneY(l), x1, laneY(l) + LANE_H, 0x28FFFFFF);
        g.drawString(font, "Efectos", 6, laneY(0) + 4, 0xFFAAAAAA, true);
        int[] lanes = fxLanes();
        for (int i = 0; i < CinematicPlayer.fxCount(); i++) {
            CinematicPlayer.FxInfo f = CinematicPlayer.fxInfo(i);
            String label = f.kind().equals("particles") ? f.shape() + " " + f.particle() : fxKindLabel(f.kind());
            drawClip(g, timeToX(f.t()), timeToX(f.t() + f.duration()), laneY(lanes[i]), fxColor(f.kind()), i == selectedFx, label, null, pxPerSec);
        }
    }

    private boolean fxTimelineClick(int mx, int my) {
        clampView();
        int[] lanes = fxLanes();
        for (int i = CinematicPlayer.fxCount() - 1; i >= 0; i--) {
            int y = laneY(lanes[i]);
            if (my < y || my >= y + LANE_H) continue;
            CinematicPlayer.FxInfo f = CinematicPlayer.fxInfo(i);
            int bx0 = timeToX(f.t()), bx1 = Math.max(timeToX(f.t() + f.duration()), bx0 + 6);
            int kind = clipHit(mx, bx0, bx1);
            if (kind > 0) {
                selectedFx = i;
                dragKind = 5 + kind; // 6 = mover, 7 = recortar el inicio, 8 = recortar el final
                dragIndex = i;
                dragMoved = false;
                pressX = mx;
                dragT0 = f.t();
                dragLen0 = f.duration();
                dragEnd0 = f.t() + f.duration();
                dragGrab = xToTime(mx) - f.t();
                return true;
            }
        }
        scrubbing = true;
        seekFromMouse(mx);
        return true;
    }

    private void handleFxDrag(int mx) {
        if (!dragMoved) {
            if (Math.abs(mx - pressX) < 3) return;
            dragMoved = true;
            CinematicPlayer.pausePlayback();
        }
        double dur = CinematicPlayer.duration();
        List<Double> others = new ArrayList<>();
        for (int i = 0; i < CinematicPlayer.fxCount(); i++) {
            if (i == dragIndex) continue;
            CinematicPlayer.FxInfo f = CinematicPlayer.fxInfo(i);
            others.add(f.t());
            others.add(f.t() + f.duration());
        }
        int idx;
        if (dragKind == 6) {
            double nt = Math.max(0.0, Math.min(dur - 0.1, snapKeyTime(xToTime(mx) - dragGrab, others, -999)));
            idx = CinematicPlayer.setFxTiming(dragIndex, nt, dragLen0, false);
        } else if (dragKind == 7) {
            double ns = Math.max(0.0, Math.min(dragEnd0 - 0.2, snapKeyTime(xToTime(mx), others, -999)));
            idx = CinematicPlayer.setFxTiming(dragIndex, ns, dragEnd0 - ns, false);
        } else {
            double ne = Math.max(dragT0 + 0.2, snapKeyTime(xToTime(mx), others, -999));
            idx = CinematicPlayer.setFxTiming(dragIndex, dragT0, ne - dragT0, false);
        }
        dragIndex = idx;
        selectedFx = idx;
    }

    // ------------------------------------------------------------ editor de audio (linea de texto y sonido)
    private int textRulerY() { return height - panelH() + 8; }
    private int subLaneY() { return textRulerY() + 18; }
    private int audioLaneY(int lane) { return textRulerY() + 36 + lane * (LANE_H + 2); }
    private int lanesBottom() { return audioLaneY(MAX_LANES - 1) + LANE_H; }

    /** Mantiene la zona visible dentro de la escena (sin zoom se ve todo). */
    private void clampView() {
        double dur = Math.max(0.001, CinematicPlayer.duration());
        if (viewFull || viewSpan <= 0 || viewSpan >= dur) {
            viewFull = true;
            viewSpan = dur;
            viewStart = 0;
            return;
        }
        viewSpan = Math.max(Math.min(0.05, dur), viewSpan);
        viewStart = Math.max(0.0, Math.min(viewStart, dur - viewSpan));
    }

    private int timeToX(double t) { return tlX0() + (int) Math.round((t - viewStart) / viewSpan * (tlX1() - tlX0())); }

    private double xToTime(int x) { return viewStart + (x - tlX0()) / (double) (tlX1() - tlX0()) * viewSpan; }

    private void zoomText(double mouseX, double scrollY) {
        clampView();
        double dur = Math.max(0.001, CinematicPlayer.duration());
        if (held.contains(GLFW.GLFW_KEY_LEFT_SHIFT) || held.contains(GLFW.GLFW_KEY_RIGHT_SHIFT)) {
            viewFull = false;
            viewStart += -scrollY * viewSpan * 0.12;
            clampView();
            return;
        }
        double anchor = xToTime((int) mouseX);
        double newSpan = Math.max(Math.min(0.05, dur), Math.min(dur, viewSpan * (scrollY > 0 ? 0.8 : 1.25)));
        viewStart = anchor - (anchor - viewStart) * newSpan / viewSpan;
        viewSpan = newSpan;
        viewFull = newSpan >= dur - 1e-6;
        clampView();
    }

    private static float smoothStep(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return (float) (x * x * (3 - 2 * x));
    }

    private static int audioColor(String sound) {
        if (sound.contains(":music.")) return 0xFFFFB347;
        if (sound.contains(":dialog.")) return 0xFF7BE0A4;
        return 0xFF4FC3F7;
    }

    private String fit(String text, int maxW) {
        if (font.width(text) <= maxW) return text;
        while (text.length() > 1 && font.width(text + "..") > maxW) text = text.substring(0, text.length() - 1);
        return text + "..";
    }

    private static String rulerLabel(double s, double step) {
        if (step < 0.1) return String.format(Locale.ROOT, "%.2fs", s);
        if (step < 1) return String.format(Locale.ROOT, "%.1fs", s);
        int total = (int) Math.floor(s + 1e-6);
        int m = total / 60;
        return m > 0 ? String.format(Locale.ROOT, "%d:%02d", m, total % 60) : total + "s";
    }

    /** Fila de cada audio: los que se pisan en el tiempo se apilan en filas distintas. */
    private int[] audioLanes() {
        int n = CinematicPlayer.audioCount();
        int[] lanes = new int[n];
        double[] laneEnd = new double[MAX_LANES];
        for (int i = 0; i < n; i++) {
            CinematicPlayer.AudioInfo a = CinematicPlayer.audioInfo(i);
            int lane = MAX_LANES - 1;
            for (int l = 0; l < MAX_LANES; l++) {
                if (laneEnd[l] <= a.t() + 1e-6) { lane = l; break; }
            }
            lanes[i] = lane;
            laneEnd[lane] = Math.max(laneEnd[lane], a.t() + CinematicPlayer.audioEffectiveLength(i));
        }
        return lanes;
    }

    private void renderTextLanes(GuiGraphics g) {
        int x0 = tlX0(), x1 = tlX1(), w = x1 - x0;
        double pxPerSec = w / viewSpan;

        // filas
        g.fill(x0, subLaneY(), x1, subLaneY() + LANE_H, 0x30FFFFFF);
        g.drawString(font, "Subtitulos", 6, subLaneY() + 4, 0xFFAAAAAA, true);
        for (int l = 0; l < MAX_LANES; l++) g.fill(x0, audioLaneY(l), x1, audioLaneY(l) + LANE_H, 0x20FFFFFF);
        g.drawString(font, "Audio", 6, audioLaneY(0) + 4, 0xFFAAAAAA, true);

        // subtitulos
        for (int i = 0; i < CinematicPlayer.subtitleCount(); i++) {
            CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(i);
            drawClip(g, timeToX(sub.t()), timeToX(sub.t() + sub.duration()), subLaneY(), 0xFF7FC8FF, i == selectedSub,
                    (sub.speaker().isEmpty() ? "" : sub.speaker() + ": ") + sub.text(), null, pxPerSec);
        }

        // audios
        int[] lanes = audioLanes();
        for (int i = 0; i < CinematicPlayer.audioCount(); i++) {
            CinematicPlayer.AudioInfo a = CinematicPlayer.audioInfo(i);
            double len = CinematicPlayer.audioEffectiveLength(i);
            drawClip(g, timeToX(a.t()), timeToX(a.t() + len), audioLaneY(lanes[i]), audioColor(a.sound()), i == selectedAudio,
                    a.sound().replace("enzoland-5-mod:", ""), a, pxPerSec);
        }
    }

    /** Dibuja un bloque (subtitulo o audio) con sus bordes de recorte y, si tiene, la rampa de fade in / fade out. */
    private void drawClip(GuiGraphics g, int bx0, int bx1, int y, int color, boolean selected, String label,
                          CinematicPlayer.AudioInfo audio, double pxPerSec) {
        int x0 = tlX0(), x1 = tlX1();
        bx1 = Math.max(bx1, bx0 + 6);
        int cx0 = Math.max(x0, bx0), cx1 = Math.min(x1, bx1);
        if (cx1 <= cx0) return;
        int rgb = color & 0xFFFFFF;
        g.fill(cx0, y, cx1, y + LANE_H, 0xB0000000 | rgb);
        if (audio != null) { // rampas de fade: se oscurece lo que todavia no suena a pleno volumen
            int fin = (int) Math.round(audio.fadeIn() * pxPerSec);
            for (int c = 0; c < fin && bx0 + c < cx1; c++) {
                if (bx0 + c < cx0) continue;
                int dark = (int) Math.round((1 - smoothStep((c + 0.5) / fin)) * LANE_H);
                g.fill(bx0 + c, y, bx0 + c + 1, y + dark, 0xC0000000);
            }
            int fout = (int) Math.round(audio.fadeOut() * pxPerSec);
            for (int c = 0; c < fout && bx1 - 1 - c >= cx0; c++) {
                if (bx1 - 1 - c >= cx1) continue;
                int dark = (int) Math.round((1 - smoothStep((c + 0.5) / fout)) * LANE_H);
                g.fill(bx1 - 1 - c, y, bx1 - c, y + dark, 0xC0000000);
            }
        }
        int border = selected ? 0xFFFFFFFF : (0xFF000000 | rgb);
        g.fill(cx0, y, cx1, y + 1, border);
        g.fill(cx0, y + LANE_H - 1, cx1, y + LANE_H, border);
        if (bx0 >= x0) g.fill(bx0, y, bx0 + 3, y + LANE_H, selected ? 0xFFFFFFFF : 0xFF000000 | rgb);
        if (bx1 <= x1) g.fill(bx1 - 3, y, bx1, y + LANE_H, selected ? 0xFFFFFFFF : 0xFF000000 | rgb);
        int room = cx1 - cx0 - 10;
        if (room > 18) g.drawString(font, fit(label, room), cx0 + 5, y + 4, 0xFFFFFFFF, true);
    }

    /** Que hay bajo el mouse en la linea de texto y sonido: {esAudio, indice, tipo (1 mover, 2 inicio, 3 final)} o null. */
    private int[] textHit(int mx, int my) {
        int[] lanes = audioLanes();
        for (int i = CinematicPlayer.audioCount() - 1; i >= 0; i--) {
            int y = audioLaneY(lanes[i]);
            if (my < y || my >= y + LANE_H) continue;
            CinematicPlayer.AudioInfo a = CinematicPlayer.audioInfo(i);
            int bx0 = timeToX(a.t()), bx1 = Math.max(timeToX(a.t() + CinematicPlayer.audioEffectiveLength(i)), bx0 + 6);
            int kind = clipHit(mx, bx0, bx1);
            if (kind > 0) return new int[]{1, i, kind};
        }
        if (my >= subLaneY() && my < subLaneY() + LANE_H) {
            for (int i = CinematicPlayer.subtitleCount() - 1; i >= 0; i--) {
                CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(i);
                int bx0 = timeToX(sub.t()), bx1 = Math.max(timeToX(sub.t() + sub.duration()), bx0 + 6);
                int kind = clipHit(mx, bx0, bx1);
                if (kind > 0) return new int[]{0, i, kind};
            }
        }
        return null;
    }

    private static int clipHit(int mx, int bx0, int bx1) {
        if (mx < bx0 - 2 || mx > bx1 + 2) return 0;
        if (bx1 - bx0 >= 14) {
            if (mx <= bx0 + 4) return 2;
            if (mx >= bx1 - 4) return 3;
        }
        return 1;
    }

    private boolean textTimelineClick(int mx, int my) {
        clampView();
        int[] hit = (my >= subLaneY() - 2) ? textHit(mx, my) : null;
        if (hit != null) {
            dragAudio = hit[0] == 1;
            dragIndex = hit[1];
            dragKind = hit[2];
            dragMoved = false;
            pressX = mx;
            double start, len, offset = 0, file = -1;
            if (dragAudio) {
                CinematicPlayer.AudioInfo a = CinematicPlayer.audioInfo(dragIndex);
                selectedAudio = dragIndex;
                selectedSub = -1;
                start = a.t();
                len = a.length();
                offset = a.offset();
                file = CinematicPlayer.soundFileDuration(a.sound());
                dragEnd0 = start + CinematicPlayer.audioEffectiveLength(dragIndex);
            } else {
                CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(dragIndex);
                selectedSub = dragIndex;
                selectedAudio = -1;
                start = sub.t();
                len = sub.duration();
                dragEnd0 = start + sub.duration();
            }
            dragT0 = start;
            dragLen0 = len;
            dragOffset0 = offset;
            dragFile = file;
            dragGrab = xToTime(mx) - start;
            return true;
        }
        scrubbing = true; // clic en la regla o en un espacio vacio: mueve el cursor
        seekFromMouse(mx);
        return true;
    }

    /** Cerca de los bordes de otros bloques, del cursor y de los segundos redondos el arrastre se "pega". */
    private double snapTime(double t) {
        double dur = CinematicPlayer.duration();
        double threshold = 6.0 * viewSpan / Math.max(1, tlX1() - tlX0());
        List<Double> candidates = new ArrayList<>(List.of(0.0, dur, CinematicPlayer.timeSeconds()));
        for (int i = 0; i < CinematicPlayer.audioCount(); i++) {
            if (dragAudio && i == dragIndex) continue;
            CinematicPlayer.AudioInfo a = CinematicPlayer.audioInfo(i);
            candidates.add(a.t());
            candidates.add(a.t() + CinematicPlayer.audioEffectiveLength(i));
        }
        for (int i = 0; i < CinematicPlayer.subtitleCount(); i++) {
            if (!dragAudio && i == dragIndex) continue;
            CinematicPlayer.SubtitleInfo sub = CinematicPlayer.subtitleInfo(i);
            candidates.add(sub.t());
            candidates.add(sub.t() + sub.duration());
        }
        double best = Double.NaN, bestDist = threshold;
        for (double c : candidates) {
            if (Math.abs(c - t) < bestDist) { best = c; bestDist = Math.abs(c - t); }
        }
        if (!Double.isNaN(best)) return best;
        double grid = viewSpan < 4 ? 100.0 : 20.0;
        return Math.round(t * grid) / grid;
    }

    private void handleTextDrag(int mx) {
        if (!dragMoved) {
            if (Math.abs(mx - pressX) < 3) return;
            dragMoved = true;
            CinematicPlayer.pausePlayback(); // al editar los bloques los indices cambian: se detiene la reproduccion
        }
        double dur = CinematicPlayer.duration();
        double mt = snapTime(xToTime(mx));
        if (dragAudio) {
            int idx;
            if (dragKind == 1) {
                double nt = Math.max(0.0, Math.min(dur - 0.1, snapTime(xToTime(mx) - dragGrab + 0.0) ));
                idx = CinematicPlayer.setAudioTiming(dragIndex, nt, dragOffset0, dragLen0, false);
            } else if (dragKind == 2) {
                double lo = Math.max(0.0, dragT0 - dragOffset0);
                double ns = Math.max(lo, Math.min(dragEnd0 - 0.1, mt));
                double newLen = dragLen0 > 0 ? dragEnd0 - ns : 0.0;
                idx = CinematicPlayer.setAudioTiming(dragIndex, ns, dragOffset0 + (ns - dragT0), newLen, false);
            } else {
                double maxEnd = dragFile > 0 ? dragT0 + dragFile - dragOffset0 : dragT0 + dur;
                double ne = Math.max(dragT0 + 0.1, Math.min(maxEnd, mt));
                double newLen = (dragFile > 0 && ne >= maxEnd - 0.02) ? 0.0 : ne - dragT0;
                idx = CinematicPlayer.setAudioTiming(dragIndex, dragT0, dragOffset0, newLen, false);
            }
            dragIndex = idx;
            selectedAudio = idx;
        } else {
            int idx;
            if (dragKind == 1) {
                double nt = Math.max(0.0, Math.min(dur - 0.3, snapTime(xToTime(mx) - dragGrab)));
                idx = CinematicPlayer.setSubtitleTiming(dragIndex, nt, dragLen0, false);
            } else if (dragKind == 2) {
                double ns = Math.max(0.0, Math.min(dragEnd0 - 0.3, mt));
                idx = CinematicPlayer.setSubtitleTiming(dragIndex, ns, dragEnd0 - ns, false);
            } else {
                idx = CinematicPlayer.setSubtitleTiming(dragIndex, dragT0, Math.max(0.3, mt - dragT0), false);
            }
            dragIndex = idx;
            selectedSub = idx;
        }
    }

    private void cutSelectedAudio() {
        if (selectedAudio < 0) {
            toast("Elegi un audio de la linea para cortarlo");
            return;
        }
        int idx = CinematicPlayer.splitAudio(selectedAudio, CinematicPlayer.timeSeconds());
        if (idx < 0) {
            toast("Pone el cursor dentro del audio para cortarlo");
        } else {
            selectedAudio = idx;
            toast("Audio cortado en dos");
        }
    }

    // ------------------------------------------------------------ entrada
    private boolean overTimeline(int mx, int my) {
        return my >= height - panelH() - 6 && mx >= tlX0() - 6 && mx <= tlX1() + 6;
    }

    /** Indice de la clave de camara cuya marca esta bajo el mouse, o -1. */
    private int cameraKeyAt(int mx, int my) {
        if (timelineMode != 0) return -1;
        int y = laneY(0);
        if (my < y - 3 || my > y + LANE_H + 3) return -1;
        List<Double> times = CinematicPlayer.cameraKeyTimes();
        int best = -1, bestDist = 8;
        for (int i = 0; i < times.size(); i++) {
            int d = Math.abs(mx - timeToX(times.get(i)));
            if (d <= bestDist) { bestDist = d; best = i; }
        }
        return best;
    }

    /** {fila, instante} de la clave del actor elegido que esta bajo el mouse, o null. */
    private double[] actorKeyAt(int mx, int my) {
        if (selectedActor == null || timelineMode != 1) return null;
        List<List<Double>> rows = actorRows();
        for (int r = 0; r < 4; r++) {
            int y = laneY(r);
            if (my < y - 2 || my > y + LANE_H + 2) continue;
            double bestT = -1;
            int bestDist = 8;
            for (double k : rows.get(r)) {
                int d = Math.abs(mx - timeToX(k));
                if (d <= bestDist) { bestDist = d; bestT = k; }
            }
            if (bestT >= 0) return new double[]{r, bestT};
        }
        return null;
    }

    private void seekFromMouse(int mx) {
        clampView();
        CinematicPlayer.seek(Math.max(0.0, Math.min(CinematicPlayer.duration(), xToTime(mx))));
    }

    /** Cerca de las otras claves, del cursor y de las marcas de la regla el arrastre se "pega". */
    private double snapKeyTime(double t, List<Double> others, double selfTime) {
        double dur = CinematicPlayer.duration();
        double threshold = 6.0 * viewSpan / Math.max(1, tlX1() - tlX0());
        List<Double> candidates = new ArrayList<>(List.of(0.0, dur, CinematicPlayer.timeSeconds()));
        for (double o : others) if (Math.abs(o - selfTime) > 0.006) candidates.add(o);
        double best = Double.NaN, bestDist = threshold;
        for (double c : candidates) {
            if (Math.abs(c - t) < bestDist) { best = c; bestDist = Math.abs(c - t); }
        }
        if (!Double.isNaN(best)) return best;
        double grid = viewSpan < 4 ? 100.0 : 20.0;
        return Math.round(t * grid) / grid;
    }

    private void handleKeyDrag(int mx) {
        if (!dragMoved) {
            if (Math.abs(mx - pressX) < 3) return;
            dragMoved = true;
            CinematicPlayer.pausePlayback();
        }
        double dur = CinematicPlayer.duration();
        if (dragKind == 4) {
            CinematicPlayer.KeyInfo k = CinematicPlayer.cameraKeyInfo(dragIndex);
            if (k == null) return;
            double nt = Math.max(0.0, Math.min(dur, snapKeyTime(xToTime(mx), CinematicPlayer.cameraKeyTimes(), k.t())));
            int idx = CinematicPlayer.adjustKey(dragIndex, "t", nt - k.t());
            dragIndex = idx;
            selectedKey = idx;
        } else if (selectedActor != null && selRow >= 0) {
            double nt = Math.max(0.0, Math.min(dur, snapKeyTime(xToTime(mx), actorRows().get(selRow), selTime)));
            CinematicPlayer.moveActorKeys(selectedActor, selRow, selTime, nt);
            // si la clave no se movio (habia otra en ese lugar) selTime sigue siendo el de antes
            for (double k : actorRows().get(selRow)) {
                if (Math.abs(k - Math.round(nt * 100.0) / 100.0) < 0.006) { selTime = k; break; }
            }
        }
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
        if (gizmoAvailable() && !overTimeline(mx, my)) {
            int ring = ringAt(mx, my);
            if (ring >= 0) {
                CinematicPlayer.pausePlayback();
                gizmoAxis = ring;
                double[] c = project(CinematicPlayer.actorBonePivot(selectedActor, CinematicPlayer.POSE_BONES[poseBoneIndex]));
                gizmoLastAngle = c == null ? 0 : Math.atan2(my - c[1], mx - c[0]);
                return true;
            }
            int bone = boneMarkerAt(mx, my);
            if (bone >= 0) {
                poseBoneIndex = bone;
                return true;
            }
        }
        if (overTimeline(mx, my)) {
            if (navClick(mx, my)) return true;
            if (timelineMode == 2) return textTimelineClick(mx, my);
            if (timelineMode == 3) return fxTimelineClick(mx, my);
            clampView();
            if (timelineMode == 0) {
                int hit = cameraKeyAt(mx, my);
                if (hit >= 0) { // clic sobre una clave de camara: la elige, salta a su instante y se puede arrastrar
                    CinematicPlayer.KeyInfo info = CinematicPlayer.cameraKeyInfo(hit);
                    selectedKey = hit;
                    CinematicPlayer.seek(info.t());
                    dragKind = 4;
                    dragIndex = hit;
                    dragMoved = false;
                    pressX = mx;
                    return true;
                }
            } else {
                double[] hit = actorKeyAt(mx, my);
                if (hit != null) {
                    selRow = (int) hit[0];
                    selTime = hit[1];
                    CinematicPlayer.seek(selTime);
                    dragKind = 5;
                    dragMoved = false;
                    pressX = mx;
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
        if (gizmoAxis >= 0) {
            gizmoDrag((int) event.x(), (int) event.y());
            return true;
        }
        if (navDrag != 0) {
            navDragTo((int) event.x());
            return true;
        }
        if (dragKind != 0) {
            if (dragKind >= 6) handleFxDrag((int) event.x());
            else if (dragKind >= 4) handleKeyDrag((int) event.x());
            else handleTextDrag((int) event.x());
            return true;
        }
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
        gizmoAxis = -1;
        navDrag = 0;
        if (dragKind != 0) {
            if (dragMoved) CinematicPlayer.refreshPlayback();
            dragKind = 0;
            dragMoved = false;
        }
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
        if (lookDragging && !movedPastThreshold && timelineMode == 3 && fxPlacing && selectedFx >= 0) {
            if (!CinematicPlayer.isFreeCam()) {
                toast("Pasa a la vista libre para colocar efectos");
            } else {
                Vec3 hit = pickGround((int) event.x(), (int) event.y());
                if (hit == null) toast("No se encontro el piso en ese punto");
                else {
                    CinematicPlayer.setFxPosition(selectedFx, hit);
                    fxPlacing = false;
                    toast("Efecto colocado");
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
        if (mouseY >= height - panelH() - 6) {
            zoomText(mouseX, scrollY);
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
            timelineMode = (timelineMode + 1) % 4;
            return true;
        }
        if (timelineMode == 3 && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) {
            if (selectedFx >= 0) {
                CinematicPlayer.deleteFx(selectedFx);
                selectedFx = -1;
                fxPlacing = false;
            }
            return true;
        }
        if (timelineMode != 2 && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) {
            if (timelineMode == 0 && hasSelection()) {
                CinematicPlayer.deleteCameraKey(selectedKey);
                selectedKey = -1;
            } else if (timelineMode == 1 && selectedActor != null && selRow >= 0) {
                CinematicPlayer.deleteActorKeysAt(selectedActor, selRow, selTime);
                selRow = -1;
            }
            return true;
        }
        if (timelineMode == 2 && key == GLFW.GLFW_KEY_X) {
            cutSelectedAudio();
            return true;
        }
        if (timelineMode == 2 && (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE)) {
            if (selectedAudio >= 0) {
                CinematicPlayer.deleteAudio(selectedAudio);
                selectedAudio = -1;
            } else if (selectedSub >= 0) {
                CinematicPlayer.deleteSubtitle(selectedSub);
                selectedSub = -1;
            }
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
