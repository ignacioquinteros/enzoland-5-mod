package com.example.client;

import com.example.client.gui.CinematicEditorScreen;
import com.example.client.gui.CinematicScreen;
import com.example.client.mixin.ClientMannequinAccessor;
import com.example.client.mixin.MannequinAccessor;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.zigythebird.playeranimcore.animation.AnimationController;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractModifier;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import org.lwjgl.BufferUtils;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.entity.ClientMannequin;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import java.io.InputStream;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/**
 * Reproductor de cinematicas. Lee un JSON de <carpeta del juego>/enzoland5/cinematics/<id>.json y lo ejecuta
 * solo en el cliente: actores (entidades que el servidor no ve), recorridos, camara y eventos de animacion.
 * Todos los tiempos estan en segundos. Con "anchor": "player" las posiciones son relativas a donde estas parado
 * (x = derecha, y = arriba, z = adelante, yaw 0 = hacia donde mirabas); con "world" son coordenadas absolutas.
 */
public final class CinematicPlayer {

    // ------------------------------------------------------------ datos
    private record ActorDef(String mainHand, String offHand, String skin, String model, String type, int slot) {}
    private record PosKey(double t, Vec3 pos, Double yaw) {}
    private record CamKey(double t, Vec3 pos, float yaw, float pitch, Double fov, float shake, boolean cut, String ease, float fade) {}
    private record Subtitle(double t, String speaker, String text, double duration) {}
    /** Giro (en grados) de un hueso del actor en un instante: rx = cabeceo, ry = giro, rz = inclinacion. */
    private record BoneKey(double t, String bone, float rx, float ry, float rz, float bend) {}
    /**
     * Sonido de la escena: musica o efecto que arranca en el instante t.
     * fadeIn / fadeOut en segundos; length = cuanto suena (0 = hasta que termina solo; la musica con length 0 se apaga al final de la escena);
     * reverb de 0 a 1; offset = segundo del archivo desde el que empieza a sonar (para recortar el inicio o partir un audio en dos).
     */
    /** Efecto de la escena: particulas con forma, destello de pantalla o sacudida de camara. */
    private record Fx(double t, double duration, String kind, String shape, String particle, int color, float radius, float height,
                      float rate, float speed, float size, String actor, String bone, Vec3 pos, float intensity) {}

    private record AudioCue(double t, String sound, float volume, float fadeIn, float fadeOut, double length, float reverb, double offset) {}
    /** Estado de los ojos desde el instante t: look = hacia donde miran, lids = parpados. */
    private record EyeKey(double t, String look, String lids) {}
    private record Event(double t, String actor, String anim) {}
    private record Cam(Vec3 pos, float yaw, float pitch, Double fov, float shake, float fade) {}

    private static class Cinematic {
        String id;
        double duration;
        final Map<String, ActorDef> defs = new LinkedHashMap<>();
        final Map<String, List<PosKey>> tracks = new LinkedHashMap<>();
        final List<CamKey> camera = new ArrayList<>();
        final List<Event> events = new ArrayList<>();
        final List<Subtitle> subtitles = new ArrayList<>();
        final Map<String, List<BoneKey>> poses = new LinkedHashMap<>();
        final Set<String> idleOff = new HashSet<>(); // actores con el stand desactivado
        final Map<String, Float> scales = new HashMap<>(); // escala de cada actor (1.0 = normal)
        final List<AudioCue> audio = new ArrayList<>();
        final List<Fx> fx = new ArrayList<>();
        final Set<String> eyesOn = new HashSet<>();      // actores con el sistema de ojos activado
        final Set<String> blinkOff = new HashSet<>();    // actores con el pestaneo automatico apagado
        final Map<String, List<EyeKey>> eyeKeys = new LinkedHashMap<>();
        final Map<String, EyeSetup> eyeSetups = new HashMap<>(); // pixeles de ojo y pupila elegidos por actor
        boolean bars = true;
        String anchorKind = "world";   // "world", "player" u "origin": para volver a guardar con las mismas coordenadas
        Anchor anchor;
    }

    private static class Actor {
        final String id;
        final Mannequin entity;
        final List<PosKey> keys;
        Vec3 lastPos;
        float yaw;
        boolean sprinting;
        boolean moving;
        Identifier[] eyeFrames;   // las 7 skins compuestas (una por cuadro del atlas de ojos)
        int eyeFrame = -1;
        boolean eyesTried;
        long nextBlinkMs, blinkStartMs;
        int procLid = -1, procQx = 99, procQy = 99; // ultimo estado de ojos aplicado (sistema de pixeles elegidos)
        float eyeFx, eyeFy;                         // direccion suavizada de la mirada hacia la camara
        UUID playerUuid;                            // jugador real que hace de este actor (si es de tipo jugador)
        final PoseModifier pose = new PoseModifier();
        boolean poseAttached;

        Actor(String id, Mannequin entity, List<PosKey> keys) {
            this.id = id; this.entity = entity; this.keys = keys;
        }
    }

    // ------------------------------------------------------------ estado
    private static final double WALK_THRESHOLD_BPS = 0.3;   // bloques por segundo para considerar que camina
    private static final double SPRINT_THRESHOLD_BPS = 4.5; // a partir de aca usa la animacion de correr
    private static final float AUTO_TURN_DEGREES_PER_TICK = 20f;

    private static boolean active = false;
    private static Cinematic current;
    private static long startMs;
    private static boolean previousHideGui;
    private static boolean guiHidden = false;
    private static int nextFakeId = -1_000_000;
    private static final List<Actor> actors = new ArrayList<>();
    private static final Set<Integer> firedEvents = new HashSet<>();
    private static final Set<Integer> firedSubtitles = new HashSet<>();
    private static final Set<Integer> firedAudio = new HashSet<>();
    private static final List<SoundInstance> activeSounds = new ArrayList<>();
    private static double subtitleEnd = 0;

    // --- modo editor: tiempo controlable (pausa y salto), camara libre y pantalla propia ---
    private static boolean editing = false;
    private static boolean paused = false;
    private static double pausedAt = 0;
    private static boolean freeCam = false;
    private static Vec3 freePos = Vec3.ZERO;
    private static float freeYaw = 0f, freePitch = 0f;
    private static String pendingId = null;
    private static int pendingTicks = 0;
    private static List<UUID> pendingGroup = List.of();
    private static List<UUID> currentGroup = List.of();

    private CinematicPlayer() {}

    public static boolean isActive() { return active; }

    public static boolean isActor(Entity entity) {
        for (Actor a : actors) if (a.entity == entity) return true;
        return false;
    }

    public static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("enzoland5").resolve("cinematics");
    }

    public static List<String> listIds() {
        List<String> ids = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (Stream<Path> files = Files.list(folder())) {
                files.map(p -> p.getFileName().toString())
                        .filter(n -> n.endsWith(".json"))
                        .forEach(n -> ids.add(n.substring(0, n.length() - 5)));
            }
        } catch (IOException ignored) {}
        Collections.sort(ids);
        return ids;
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.displayClientMessage(Component.literal("[cine] " + text), false);
    }

    // ------------------------------------------------------------ carga
    private static final class Anchor {
        final Vec3 origin;
        final float baseYaw;
        final Vec3 forward, right;

        Anchor(Vec3 origin, float baseYaw) {
            this.origin = origin;
            this.baseYaw = baseYaw;
            double r = Math.toRadians(baseYaw);
            this.forward = new Vec3(-Math.sin(r), 0, Math.cos(r));
            this.right = new Vec3(-Math.cos(r), 0, -Math.sin(r));
        }
    }

    private static Vec3 toWorld(double x, double y, double z, Anchor anchor) {
        if (anchor == null) return new Vec3(x, y, z);
        return anchor.origin.add(anchor.right.scale(x)).add(0, y, 0).add(anchor.forward.scale(z));
    }

    private static float yawToWorld(double yaw, Anchor anchor) {
        return (float) (anchor == null ? yaw : yaw + anchor.baseYaw);
    }

    private static Vec3 readVec(JsonArray a, Anchor anchor) {
        return toWorld(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble(), anchor);
    }

    private static String str(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }

    private static Cinematic load(String id, Anchor playerAnchor) throws IOException {
        String text = CinematicCache.get(id); // si el servidor la mando, esa version tiene prioridad
        if (text == null) {
            Path file = folder().resolve(id + ".json");
            if (!Files.exists(file)) throw new IOException("no existe " + file);
            text = Files.readString(file);
        }
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();

        String anchorKind = str(root, "anchor");
        Anchor anchor = null;
        if ("player".equals(anchorKind)) {
            anchor = playerAnchor;
        } else if ("origin".equals(anchorKind)) {
            JsonArray o = root.getAsJsonArray("origin");
            anchor = new Anchor(new Vec3(o.get(0).getAsDouble(), o.get(1).getAsDouble(), o.get(2).getAsDouble()),
                    root.has("origin_yaw") ? root.get("origin_yaw").getAsFloat() : 0f);
        }
        Cinematic c = new Cinematic();
        c.id = id;
        c.anchorKind = anchorKind == null ? "world" : anchorKind;
        c.anchor = anchor;
        c.duration = root.get("duration").getAsDouble();
        c.bars = !root.has("bars") || root.get("bars").getAsBoolean();

        if (root.has("actors")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("actors").entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                c.defs.put(e.getKey(), new ActorDef(str(o, "main_hand"), str(o, "off_hand"), str(o, "skin"), str(o, "model"),
                        str(o, "type"), o.has("slot") ? o.get("slot").getAsInt() : 0));
                if (o.has("idle") && !o.get("idle").getAsBoolean()) c.idleOff.add(e.getKey());
                if (o.has("scale")) c.scales.put(e.getKey(), o.get("scale").getAsFloat());
                if (o.has("eyes") && o.get("eyes").getAsBoolean()) c.eyesOn.add(e.getKey());
                if (o.has("blink") && !o.get("blink").getAsBoolean()) c.blinkOff.add(e.getKey());
                if (o.has("eye_area")) {
                    List<int[]> area = readPoints(o.getAsJsonArray("eye_area"));
                    List<int[]> pupil = o.has("eye_pupil") ? readPoints(o.getAsJsonArray("eye_pupil")) : new ArrayList<>();
                    c.eyeSetups.put(e.getKey(), new EyeSetup(area, pupil, o.has("eye_lid") ? o.get("eye_lid").getAsInt() : -1,
                            o.has("eye_pupil_scale") ? o.get("eye_pupil_scale").getAsFloat() : 0.6f));
                }
            }
        }

        if (root.has("tracks")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("tracks").entrySet()) {
                List<PosKey> keys = new ArrayList<>();
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    JsonObject o = el.getAsJsonObject();
                    Double yaw = o.has("yaw") ? (double) yawToWorld(o.get("yaw").getAsDouble(), anchor) : null;
                    keys.add(new PosKey(o.get("t").getAsDouble(), readVec(o.getAsJsonArray("pos"), anchor), yaw));
                }
                keys.sort(Comparator.comparingDouble(PosKey::t));
                c.tracks.put(e.getKey(), keys);
            }
        }

        if (root.has("camera")) {
            for (JsonElement el : root.getAsJsonArray("camera")) {
                JsonObject o = el.getAsJsonObject();
                JsonArray rot = o.getAsJsonArray("rot");
                c.camera.add(new CamKey(
                        o.get("t").getAsDouble(),
                        readVec(o.getAsJsonArray("pos"), anchor),
                        yawToWorld(rot.get(0).getAsDouble(), anchor),
                        rot.get(1).getAsFloat(),
                        o.has("fov") ? o.get("fov").getAsDouble() : null,
                        o.has("shake") ? o.get("shake").getAsFloat() : 0f,
                        o.has("cut") && o.get("cut").getAsBoolean(),
                        o.has("ease") ? o.get("ease").getAsString() : "linear",
                        o.has("fade") ? o.get("fade").getAsFloat() : 0f));
            }
            c.camera.sort(Comparator.comparingDouble(CamKey::t));
        }

        if (root.has("events")) {
            for (JsonElement el : root.getAsJsonArray("events")) {
                JsonObject o = el.getAsJsonObject();
                c.events.add(new Event(o.get("t").getAsDouble(), str(o, "actor"), str(o, "anim")));
            }
            c.events.sort(Comparator.comparingDouble(Event::t));
        }

        if (root.has("poses")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("poses").entrySet()) {
                List<BoneKey> list = new ArrayList<>();
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    JsonObject o = el.getAsJsonObject();
                    JsonArray rot = o.getAsJsonArray("rot");
                    list.add(new BoneKey(o.get("t").getAsDouble(), o.get("bone").getAsString(),
                            rot.get(0).getAsFloat(), rot.get(1).getAsFloat(), rot.get(2).getAsFloat(),
                            o.has("bend") ? o.get("bend").getAsFloat() : 0f));
                }
                list.sort(Comparator.comparingDouble(BoneKey::t));
                c.poses.put(e.getKey(), list);
            }
        }

        if (root.has("subtitles")) {
            for (JsonElement el : root.getAsJsonArray("subtitles")) {
                JsonObject o = el.getAsJsonObject();
                String speaker = str(o, "speaker");
                c.subtitles.add(new Subtitle(o.get("t").getAsDouble(), speaker == null ? "" : speaker,
                        o.get("text").getAsString(), o.has("duration") ? o.get("duration").getAsDouble() : 3.0));
            }
            c.subtitles.sort(Comparator.comparingDouble(Subtitle::t));
        }

        if (root.has("audio")) {
            for (JsonElement el : root.getAsJsonArray("audio")) {
                JsonObject o = el.getAsJsonObject();
                c.audio.add(new AudioCue(o.get("t").getAsDouble(), o.get("sound").getAsString(),
                        o.has("volume") ? o.get("volume").getAsFloat() : 1.0f,
                        o.has("fade_in") ? o.get("fade_in").getAsFloat() : 0f,
                        o.has("fade_out") ? o.get("fade_out").getAsFloat() : 0f,
                        o.has("length") ? o.get("length").getAsDouble() : 0.0,
                        o.has("reverb") ? o.get("reverb").getAsFloat() : 0f,
                        o.has("offset") ? o.get("offset").getAsDouble() : 0.0));
            }
            c.audio.sort(Comparator.comparingDouble(AudioCue::t));
        }

        if (root.has("eye_keys")) {
            for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("eye_keys").entrySet()) {
                List<EyeKey> list = new ArrayList<>();
                for (JsonElement el : e.getValue().getAsJsonArray()) {
                    JsonObject o = el.getAsJsonObject();
                    list.add(new EyeKey(o.get("t").getAsDouble(),
                            o.has("look") ? o.get("look").getAsString() : "front",
                            o.has("lids") ? o.get("lids").getAsString() : "open"));
                }
                list.sort(Comparator.comparingDouble(EyeKey::t));
                c.eyeKeys.put(e.getKey(), list);
            }
        }
        if (root.has("effects")) {
            for (JsonElement el : root.getAsJsonArray("effects")) {
                JsonObject o = el.getAsJsonObject();
                Vec3 pos = o.has("pos") ? readVec(o.getAsJsonArray("pos"), anchor) : null;
                c.fx.add(new Fx(o.get("t").getAsDouble(), o.has("duration") ? o.get("duration").getAsDouble() : 2.0,
                        o.has("kind") ? o.get("kind").getAsString() : "particles",
                        o.has("shape") ? o.get("shape").getAsString() : "circulo",
                        o.has("particle") ? o.get("particle").getAsString() : "flame",
                        o.has("color") ? o.get("color").getAsInt() : 0xFFFFFF,
                        o.has("radius") ? o.get("radius").getAsFloat() : 1.0f,
                        o.has("height") ? o.get("height").getAsFloat() : 2.0f,
                        o.has("rate") ? o.get("rate").getAsFloat() : 40f,
                        o.has("speed") ? o.get("speed").getAsFloat() : 1.0f,
                        o.has("size") ? o.get("size").getAsFloat() : 1.0f,
                        str(o, "actor"), str(o, "bone"), pos,
                        o.has("intensity") ? o.get("intensity").getAsFloat() : 1.0f));
            }
            c.fx.sort(Comparator.comparingDouble(Fx::t));
        }
        return c;
    }

    // ------------------------------------------------------------ control
    public static void start(String id) {
        start(id, defaultGroup());
    }

    /** Jugadores de la escena cuando no se indican: todos los del mundo por orden alfabetico (igual que el servidor). */
    private static List<UUID> defaultGroup() {
        Minecraft mc = Minecraft.getInstance();
        List<UUID> group = new ArrayList<>();
        if (mc.level != null) {
            mc.level.players().stream()
                    .sorted(Comparator.comparing((AbstractClientPlayer p) -> p.getName().getString()))
                    .forEach(p -> group.add(p.getUUID()));
        }
        return group;
    }

    /** group: los jugadores que participan, en orden (el puesto 1 del JSON es el primero de la lista). */
    public static void start(String id, List<UUID> group) {
        try {
            startInternal(id, group, false);
        } catch (Exception e) {
            report(e);
            stop();
        }
    }

    private static void startInternal(String id, List<UUID> group, boolean editor) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        stop();
        if (group.isEmpty()) group = defaultGroup(); // sin grupo (por ejemplo con /cine play) se usan los jugadores del mundo

        Cinematic c;
        try {
            c = load(id, new Anchor(mc.player.position(), (float) Enzoland5CameraState.getCameraYaw()));
        } catch (Exception e) {
            say("No se pudo cargar '" + id + "': " + e.getMessage());
            return;
        }

        for (Map.Entry<String, List<PosKey>> track : c.tracks.entrySet()) {
            if (track.getValue().isEmpty()) continue;
            ActorDef def = c.defs.get(track.getKey());
            UUID playerUuid = null;
            if (def != null && "player".equals(def.type())) {
                int index = def.slot() - 1;
                if (index < 0 || index >= group.size()) {
                    say("Actor '" + track.getKey() + "' omitido: no hay jugador para el puesto " + def.slot()
                            + " (en la escena hay " + group.size() + ").");
                    continue; // no hay jugador para ese puesto: el actor no aparece
                }
                playerUuid = group.get(index);
            }
            Mannequin m = EntityType.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
            if (m == null) { say("No se pudo crear el actor " + track.getKey()); continue; }

            m.setId(nextFakeId--); // id propio, para no chocar con los de las entidades reales del servidor
            PosKey first = track.getValue().get(0);
            Actor actor = new Actor(track.getKey(), m, track.getValue());
            actor.lastPos = first.pos();
            actor.yaw = first.yaw() != null ? first.yaw().floatValue() : yawFacingNextKey(track.getValue());
            m.setPos(first.pos().x, first.pos().y, first.pos().z);
            applyYaw(actor);

            if (def != null) {
                giveItem(m, EquipmentSlot.MAINHAND, def.mainHand());
                giveItem(m, EquipmentSlot.OFFHAND, def.offHand());
                if (playerUuid != null) applyPlayerSkin(m, playerUuid);
                else applySkin(m, def);
            }
            applyScale(m, track.getKey(), c.scales);
            actor.playerUuid = playerUuid;
            level.addEntity(m);
            actors.add(actor);
        }

        current = c;
        currentGroup = group;
        if (!c.camera.isEmpty()) {
            Vec3 cp = c.camera.get(0).pos();
            say(String.format(Locale.ROOT, "Escena '%s': %d actor(es), camara inicial en %.0f, %.0f, %.0f.",
                    id, actors.size(), cp.x, cp.y, cp.z));
        }
        firedEvents.clear();
        firedSubtitles.clear();
        subtitleEnd = 0;
        previousHideGui = mc.options.hideGui;
        mc.options.hideGui = true;
        guiHidden = true;
        firedAudio.clear();
        startMs = System.currentTimeMillis();
        active = true;
        paused = false;
        editing = editor;
        if (editor) {
            paused = true; // el editor arranca detenido en t=0, con la camara libre en el primer plano
            pausedAt = 0;
            freeCam = true;
            freePos = c.camera.isEmpty() ? mc.player.getEyePosition() : c.camera.get(0).pos();
            freeYaw = c.camera.isEmpty() ? (float) Enzoland5CameraState.getCameraYaw() : c.camera.get(0).yaw();
            freePitch = c.camera.isEmpty() ? 10f : c.camera.get(0).pitch();
            mc.execute(() -> { if (active) mc.setScreen(new CinematicEditorScreen()); });
        } else {
            freeCam = false;
            // Se abre en el proximo ciclo: si la escena se lanza desde el chat, el chat se cierra recien despues del comando.
            mc.execute(() -> { if (active) mc.setScreen(new CinematicScreen()); });
        }
    }

    /** Abre el editor con la cinematica cargada, detenida en t=0 y con camara libre. Los puestos de jugador se asignan por nombre, como en el servidor. */
    public static void startEditor(String id) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return;
            startInternal(id, defaultGroup(), true);
        } catch (Exception e) {
            report(e);
            stop();
        }
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        for (Actor a : actors) a.entity.discard();
        actors.clear();
        active = false;
        if (guiHidden) {
            mc.options.hideGui = previousHideGui;
            guiHidden = false;
        }
        stopSounds();
        recording = false;
        recSamples.clear();
        recBackup = null;
        fxPlays.clear();
        fxAcc.clear();
        releaseEyeTextures();
        current = null;
        subtitleEnd = 0;
        pendingId = null;
        editing = false;
        paused = false;
        freeCam = false;
        DialogueHud.reset();
        if (mc.screen instanceof CinematicScreen || mc.screen instanceof CinematicEditorScreen) mc.setScreen(null);
    }

    private static void giveItem(Mannequin m, EquipmentSlot slot, String itemId) {
        if (itemId == null) return;
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(itemId));
        m.setItemSlot(slot, new ItemStack(item));
    }

    /**
     * Skin propia desde una textura del mod / resource pack, sin cuentas de Mojang. Se arma el perfil con el mismo
     * formato que usa el servidor en /data merge ({texture, model}) y se le pasa al Mannequin.
     * "herrero" equivale a enzoland-5-mod:npc/herrero (textures/npc/herrero.png); tambien vale un id completo.
     */
    private static void applySkin(Mannequin m, ActorDef def) {
        if (def.skin() == null) return;
        String texture = def.skin().contains(":") ? def.skin() : "enzoland-5-mod:npc/" + def.skin();
        CompoundTag tag = new CompoundTag();
        tag.putString("texture", texture);
        tag.putString("model", def.model() != null ? def.model() : "slim");

        ResolvableProfile profile = ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
        if (profile == null) {
            say("Skin invalida: " + texture);
            return;
        }
        ((MannequinAccessor) (Object) m).invokeSetProfile(profile);
    }

    /** Lo llama el receptor del mensaje del servidor: arranca la cinematica dentro de delayTicks, con el grupo indicado (UUIDs separados por coma). */
    public static void scheduleStart(String id, int delayTicks, String viewersCsv) {
        List<UUID> group = new ArrayList<>();
        for (String part : viewersCsv.split(",")) {
            try {
                if (!part.isBlank()) group.add(UUID.fromString(part.trim()));
            } catch (IllegalArgumentException ignored) {}
        }
        pendingId = id;
        pendingTicks = Math.max(1, delayTicks);
        pendingGroup = group;
    }

    /** Skin de un jugador real para un actor: la del propio jugador si esta cargado, o la guardada de la sesion. */
    private static void applyPlayerSkin(Mannequin m, UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        PlayerSkin skin = null;
        if (mc.level != null && mc.level.getPlayerByUUID(uuid) instanceof AbstractClientPlayer player) {
            skin = player.getSkin();
        }
        if (skin == null) skin = FeaturedPlayers.cachedSkin(uuid);
        if (skin != null) ((ClientMannequinAccessor) (Object) m).invokeSetSkin(skin);
    }

    private static float yawFacingNextKey(List<PosKey> keys) {
        if (keys.size() < 2) return 0f;
        Vec3 d = keys.get(1).pos().subtract(keys.get(0).pos());
        return (float) Math.toDegrees(Math.atan2(-d.x, d.z));
    }

    private static void applyYaw(Actor a) {
        a.entity.setYRot(a.yaw);
        a.entity.setYBodyRot(a.yaw);
        a.entity.setYHeadRot(a.yaw);
    }

    private static double elapsed() { return paused ? pausedAt : (System.currentTimeMillis() - startMs) / 1000.0; }

    /** Se llama una vez por tick del cliente. */
    public static void tick() {
        if (pendingId != null && --pendingTicks <= 0) { // el servidor pidio arrancar en N ticks: todos arrancan juntos
            String id = pendingId;
            List<UUID> group = pendingGroup;
            pendingId = null;
            start(id, group);
        }
        if (!active) {
            if (!actors.isEmpty() || guiHidden) stop(); // limpieza si algo la corto en pleno frame
            return;
        }
        try {
            tickInternal();
        } catch (Exception e) {
            report(e);
            stop();
        }
    }

    private static void tickInternal() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || current == null) { stop(); return; }

        double t = elapsed();
        if (t >= current.duration) {
            if (!editing) { stop(); return; }
            if (recording) stopRecording();
            paused = true; // en el editor la escena queda detenida en el final
            pausedAt = current.duration;
            t = current.duration;
        }
        if (recording && !paused) sampleRecording(t);

        for (Actor a : actors) {
            Vec3 pos = evalPos(a.keys, t);
            Vec3 delta = pos.subtract(a.lastPos);
            double speed = delta.horizontalDistance() / 0.05; // bloques por segundo

            Double keyYaw = evalYaw(a.keys, t);
            if (keyYaw != null) {
                a.yaw = keyYaw.floatValue();
            } else if (speed > WALK_THRESHOLD_BPS) {
                float target = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
                a.yaw = turnToward(a.yaw, target, AUTO_TURN_DEGREES_PER_TICK);
            }

            a.entity.setPos(pos.x, pos.y, pos.z);
            applyYaw(a);
            a.entity.setDeltaMovement(delta);
            // La capa de movimiento de PAL lee esto para elegir entre quieto, caminar y correr.
            a.entity.walkAnimation.setSpeed(speed > WALK_THRESHOLD_BPS ? 1.0f : 0.0f);
            boolean sprint = speed > SPRINT_THRESHOLD_BPS;
            if (sprint != a.sprinting) { // solo cuando cambia, para no tocar los atributos del actor en cada tick
                a.entity.setSprinting(sprint);
                a.sprinting = sprint;
            }
            a.lastPos = pos;
            a.moving = speed > WALK_THRESHOLD_BPS;
        }

        for (Actor a : actors) {
            attachPose(a);
            updatePose(a, t);
            updateEyes(a, t);
        }

        for (int i = 0; i < current.events.size(); i++) {
            Event ev = current.events.get(i);
            if (ev.t() > t || !firedEvents.add(i)) continue;
            for (Actor a : actors) {
                if (a.id.equals(ev.actor()) && ev.anim() != null) {
                    Enzoland5MODClient.triggerActionAnimation(a.entity.getUUID(), ev.anim(), false, 1.0f);
                }
            }
        }

        for (int i = 0; i < current.subtitles.size(); i++) {
            Subtitle sub = current.subtitles.get(i);
            if (sub.t() > t || !firedSubtitles.add(i)) continue;
            DialogueHud.show(sub.speaker(), sub.text(), (int) Math.round(sub.duration() * 20));
            subtitleEnd = t + sub.duration();
        }
        if (subtitleEnd > 0 && t >= subtitleEnd) {
            DialogueHud.hide();
            subtitleEnd = 0;
        }

        if (!paused) { // en el editor, con la escena detenida no suena nada
            for (int i = 0; i < current.audio.size(); i++) {
                AudioCue cue = current.audio.get(i);
                if (cue.t() > t || !firedAudio.add(i)) continue;
                playCue(cue, false, 0.0);
            }
        }
        updateSounds(t);
        tickFx(t);
    }

    private static float turnToward(float current, float target, float maxStep) {
        float diff = ((target - current + 180f) % 360f + 360f) % 360f - 180f;
        return current + Math.max(-maxStep, Math.min(maxStep, diff));
    }

    // ------------------------------------------------------------ evaluacion de recorridos
    private static Vec3 evalPos(List<PosKey> keys, double t) {
        if (t <= keys.get(0).t()) return keys.get(0).pos();
        PosKey last = keys.get(keys.size() - 1);
        if (t >= last.t()) return last.pos();
        for (int i = 0; i < keys.size() - 1; i++) {
            PosKey a = keys.get(i), b = keys.get(i + 1);
            if (t >= a.t() && t < b.t()) {
                double u = (t - a.t()) / (b.t() - a.t());
                return a.pos().lerp(b.pos(), u);
            }
        }
        return last.pos();
    }

    private static Double evalYaw(List<PosKey> keys, double t) {
        if (t <= keys.get(0).t()) return keys.get(0).yaw();
        PosKey last = keys.get(keys.size() - 1);
        if (t >= last.t()) return last.yaw();
        for (int i = 0; i < keys.size() - 1; i++) {
            PosKey a = keys.get(i), b = keys.get(i + 1);
            if (t >= a.t() && t < b.t()) {
                if (a.yaw() == null || b.yaw() == null) return null; // sin yaw explicito: mira hacia donde camina
                double u = (t - a.t()) / (b.t() - a.t());
                return a.yaw() + angleDiff(b.yaw(), a.yaw()) * u;
            }
        }
        return last.yaw();
    }

    private static double angleDiff(double to, double from) {
        return ((to - from + 180.0) % 360.0 + 360.0) % 360.0 - 180.0;
    }

    // ------------------------------------------------------------ camara (se lee en cada frame desde CameraMixin)
    private static double ease(String type, double u) {
        return switch (type) {
            case "smooth" -> u * u * (3 - 2 * u);
            case "in" -> u * u;
            case "out" -> 1 - (1 - u) * (1 - u);
            default -> u;
        };
    }

    private static Vec3 catmullRom(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, double u) {
        double u2 = u * u, u3 = u2 * u;
        return new Vec3(
                cr(p0.x, p1.x, p2.x, p3.x, u, u2, u3),
                cr(p0.y, p1.y, p2.y, p3.y, u, u2, u3),
                cr(p0.z, p1.z, p2.z, p3.z, u, u2, u3));
    }

    private static double cr(double p0, double p1, double p2, double p3, double u, double u2, double u3) {
        return 0.5 * ((2 * p1) + (-p0 + p2) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u2 + (-p0 + 3 * p1 - 3 * p2 + p3) * u3);
    }

    private static Cam fromKey(CamKey k) {
        return new Cam(k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), k.fade());
    }

    private static Cam evalCamera() {
        List<CamKey> keys = current.camera;
        double t = elapsed();
        if (keys.isEmpty()) {
            Vec3 p = Minecraft.getInstance().player.getEyePosition();
            return new Cam(p, 0f, 0f, null, 0f, 0f);
        }
        if (t <= keys.get(0).t()) return fromKey(keys.get(0));
        CamKey last = keys.get(keys.size() - 1);
        if (t >= last.t()) return fromKey(last);

        for (int i = 0; i < keys.size() - 1; i++) {
            CamKey a = keys.get(i), b = keys.get(i + 1);
            if (t < a.t() || t >= b.t()) continue;
            if (b.cut()) return fromKey(a); // corte directo: se mantiene el plano hasta el instante del corte

            double e = ease(a.ease(), (t - a.t()) / (b.t() - a.t()));
            Vec3 p0 = (i > 0 && !a.cut()) ? keys.get(i - 1).pos() : a.pos();
            Vec3 p3 = (i + 2 < keys.size() && !keys.get(i + 2).cut()) ? keys.get(i + 2).pos() : b.pos();
            Vec3 pos = catmullRom(p0, a.pos(), b.pos(), p3, e);

            float yaw = (float) (a.yaw() + angleDiff(b.yaw(), a.yaw()) * e);
            float pitch = (float) (a.pitch() + (b.pitch() - a.pitch()) * e);
            Double fov = a.fov();
            if (a.fov() != null && b.fov() != null) {
                fov = a.fov() + (b.fov() - a.fov()) * e;
            }
            float shake = (float) (a.shake() + (b.shake() - a.shake()) * e);
            float fade = (float) (a.fade() + (b.fade() - a.fade()) * e);
            return new Cam(pos, yaw, pitch, fov, shake, fade);
        }
        return fromKey(last);
    }

    private static Cam evalCameraSafe() {
        try {
            return evalCamera();
        } catch (RuntimeException e) {
            report(e);
            active = false; // el proximo tick limpia los actores y devuelve el HUD
            Minecraft mc = Minecraft.getInstance();
            return new Cam(mc.player.getEyePosition(), mc.player.getYRot(), mc.player.getXRot(), null, 0f, 0f);
        }
    }

    private static void report(Exception e) {
        say("ERROR en la cinematica: " + e);
        e.printStackTrace();
    }

    // ------------------------------------------------------------ API del editor
    public static boolean isEditing() { return editing; }
    public static boolean isPaused() { return paused; }
    public static boolean isFreeCam() { return freeCam; }
    public static float freeYaw() { return freeYaw; }
    public static float freePitch() { return freePitch; }

    /** Alterna reproducir / pausar. Si estaba detenida al final, vuelve a empezar. */
    public static void togglePause() {
        if (current == null) return;
        if (paused) {
            if (pausedAt >= current.duration - 0.01) seek(0);
            startMs = System.currentTimeMillis() - (long) (pausedAt * 1000);
            paused = false;
            firedAudio.clear();
            for (int i = 0; i < current.audio.size(); i++) if (current.audio.get(i).t() <= pausedAt) firedAudio.add(i);
            resumeCuesAt(pausedAt);
        } else {
            if (recording) stopRecording();
            pausedAt = elapsed();
            paused = true;
            stopSounds();
        }
    }

    public static void pausePlayback() {
        if (recording) stopRecording();
        if (current != null && !paused) {
            pausedAt = elapsed();
            paused = true;
            stopSounds();
        }
    }

    /** Salta a un instante de la escena: reposiciona actores, subtitulos y eventos como si la escena hubiera llegado hasta ahi. */
    public static void seek(double target) {
        if (current == null) return;
        double t = Math.max(0.0, Math.min(current.duration, target));
        if (paused) pausedAt = t;
        else startMs = System.currentTimeMillis() - (long) (t * 1000);

        firedEvents.clear();
        firedSubtitles.clear();
        subtitleEnd = 0;
        DialogueHud.reset();
        stopSounds();
        firedAudio.clear();
        for (int i = 0; i < current.audio.size(); i++) {
            if (current.audio.get(i).t() <= t) firedAudio.add(i);
        }
        fxAcc.clear();
        if (!paused) resumeCuesAt(t);
        for (int i = 0; i < current.events.size(); i++) {
            if (current.events.get(i).t() <= t) firedEvents.add(i);
        }
        for (int i = 0; i < current.subtitles.size(); i++) {
            Subtitle sub = current.subtitles.get(i);
            if (sub.t() > t) continue;
            firedSubtitles.add(i);
            if (t < sub.t() + sub.duration()) {
                DialogueHud.show(sub.speaker(), sub.text(), (int) Math.round(sub.duration() * 20));
                subtitleEnd = sub.t() + sub.duration();
            }
        }

        for (Actor a : actors) {
            Vec3 pos = evalPos(a.keys, t);
            a.lastPos = pos;
            Double keyYaw = evalYaw(a.keys, t);
            if (keyYaw != null) a.yaw = keyYaw.floatValue();
            a.entity.setPos(pos.x, pos.y, pos.z);
            applyYaw(a);
            a.entity.setDeltaMovement(Vec3.ZERO);
            a.entity.walkAnimation.setSpeed(0f);
            attachPose(a);
            updatePose(a, t);
            updateEyes(a, t);
        }
    }

    /** Camara libre del editor. Al activarla arranca desde donde esta la camara de la escena en ese momento. */
    public static void setFreeCam(boolean on) {
        if (on && !freeCam && current != null) {
            Cam c = evalCameraSafe();
            freePos = c.pos();
            freeYaw = c.yaw();
            freePitch = c.pitch();
        }
        freeCam = on;
    }

    public static void moveFreeCam(double dx, double dy, double dz) { freePos = freePos.add(dx, dy, dz); }

    public static void rotateFreeCam(float dYaw, float dPitch) {
        freeYaw += dYaw;
        freePitch = Math.max(-90f, Math.min(90f, freePitch + dPitch));
    }

    public static List<Double> cameraKeyTimes() {
        List<Double> times = new ArrayList<>();
        if (current != null) for (CamKey k : current.camera) times.add(k.t());
        return times;
    }

    public static List<Double> subtitleTimes() {
        List<Double> times = new ArrayList<>();
        if (current != null) for (Subtitle sub : current.subtitles) times.add(sub.t());
        return times;
    }

    public static List<Double> eventTimes() {
        List<Double> times = new ArrayList<>();
        if (current != null) for (Event ev : current.events) times.add(ev.t());
        return times;
    }

    // ------------------------------------------------------------ subtitulos y audio
    public record SubtitleInfo(double t, String speaker, String text, double duration) {}
    public record AudioInfo(double t, String sound, float volume, float fadeIn, float fadeOut, double length, float reverb, double offset) {}

    public static int subtitleCount() { return current == null ? 0 : current.subtitles.size(); }

    public static SubtitleInfo subtitleInfo(int i) {
        if (current == null || i < 0 || i >= current.subtitles.size()) return null;
        Subtitle sub = current.subtitles.get(i);
        return new SubtitleInfo(sub.t(), sub.speaker(), sub.text(), sub.duration());
    }

    private static int replaceSubtitle(int i, Subtitle ns) { return replaceSubtitle(i, ns, true); }

    private static int replaceSubtitle(int i, Subtitle ns, boolean reseek) {
        current.subtitles.set(i, ns);
        current.subtitles.sort(Comparator.comparingDouble(Subtitle::t));
        int index = current.subtitles.indexOf(ns);
        if (reseek) seek(elapsed()); // los indices cambiaron: se recalcula que subtitulo corresponde mostrar ahora
        return index;
    }

    /** Agrega un subtitulo en el instante t. La duracion se calcula segun el largo del texto y se puede ajustar. */
    public static int addSubtitle(double t, String speaker, String text) {
        if (current == null) return -1;
        double duration = round2(Math.max(2.0, text.length() / 14.0 + 1.0));
        Subtitle ns = new Subtitle(round2(t), speaker, text, duration);
        current.subtitles.add(ns);
        current.subtitles.sort(Comparator.comparingDouble(Subtitle::t));
        int index = current.subtitles.indexOf(ns);
        seek(elapsed());
        return index;
    }

    public static int setSubtitleText(int i, String text) {
        SubtitleInfo s = subtitleInfo(i);
        return s == null ? i : replaceSubtitle(i, new Subtitle(s.t(), s.speaker(), text, s.duration()));
    }

    public static int setSubtitleSpeaker(int i, String speaker) {
        SubtitleInfo s = subtitleInfo(i);
        return s == null ? i : replaceSubtitle(i, new Subtitle(s.t(), speaker, s.text(), s.duration()));
    }

    /** field: "t" o "duration". */
    public static int adjustSubtitle(int i, String field, double delta) {
        SubtitleInfo s = subtitleInfo(i);
        if (s == null) return i;
        double t = field.equals("t") ? round2(Math.max(0.0, Math.min(current.duration, s.t() + delta))) : s.t();
        double d = field.equals("duration") ? round2(Math.max(0.5, s.duration() + delta)) : s.duration();
        return replaceSubtitle(i, new Subtitle(t, s.speaker(), s.text(), d));
    }

    public static void deleteSubtitle(int i) {
        if (current == null || i < 0 || i >= current.subtitles.size()) return;
        current.subtitles.remove(i);
        seek(elapsed());
    }

    public static int audioCount() { return current == null ? 0 : current.audio.size(); }

    public static AudioInfo audioInfo(int i) {
        if (current == null || i < 0 || i >= current.audio.size()) return null;
        AudioCue cue = current.audio.get(i);
        return new AudioInfo(cue.t(), cue.sound(), cue.volume(), cue.fadeIn(), cue.fadeOut(), cue.length(), cue.reverb(), cue.offset());
    }

    public static List<Double> audioTimes() {
        List<Double> times = new ArrayList<>();
        if (current != null) for (AudioCue cue : current.audio) times.add(cue.t());
        return times;
    }

    private static int replaceAudio(int i, AudioCue nc) { return replaceAudio(i, nc, true); }

    private static int replaceAudio(int i, AudioCue nc, boolean reseek) {
        current.audio.set(i, nc);
        current.audio.sort(Comparator.comparingDouble(AudioCue::t));
        int index = current.audio.indexOf(nc);
        if (reseek) seek(elapsed());
        return index;
    }

    public static int addAudio(double t, String sound) {
        if (current == null) return -1;
        AudioCue nc = new AudioCue(round2(t), sound, 1.0f, 0f, 0f, 0.0, 0f, 0.0);
        current.audio.add(nc);
        current.audio.sort(Comparator.comparingDouble(AudioCue::t));
        int index = current.audio.indexOf(nc);
        seek(elapsed());
        return index;
    }

    /** field: "t", "volume", "fadein", "fadeout", "length" o "reverb". */
    public static int adjustAudio(int i, String field, double delta) {
        AudioInfo a = audioInfo(i);
        if (a == null) return i;
        double t = a.t();
        float volume = a.volume(), fadeIn = a.fadeIn(), fadeOut = a.fadeOut(), reverb = a.reverb();
        double length = a.length();
        switch (field) {
            case "t" -> t = round2(Math.max(0.0, Math.min(current.duration, a.t() + delta)));
            case "volume" -> volume = (float) Math.max(0.0, Math.min(2.0, round2(a.volume() + delta)));
            case "fadein" -> fadeIn = (float) Math.max(0.0, Math.min(30.0, round2(a.fadeIn() + delta)));
            case "fadeout" -> fadeOut = (float) Math.max(0.0, Math.min(30.0, round2(a.fadeOut() + delta)));
            case "length" -> {
                // 0 = automatico; al subir desde 0 arranca en 1 s, y al bajar de 1 s vuelve a automatico
                double v = round2(a.length() + delta);
                length = v < 0.5 ? 0.0 : Math.min(600.0, Math.max(1.0, v));
            }
            case "reverb" -> reverb = (float) Math.max(0.0, Math.min(1.0, round2(a.reverb() + delta)));
            default -> { }
        }
        return replaceAudio(i, new AudioCue(t, a.sound(), volume, fadeIn, fadeOut, length, reverb, a.offset()));
    }

    public static void deleteAudio(int i) {
        if (current == null || i < 0 || i >= current.audio.size()) return;
        current.audio.remove(i);
        seek(elapsed());
    }

    /** Fija cuando empieza un audio, desde que segundo del archivo y cuanto dura (0 = hasta el final del archivo). */
    public static int setAudioTiming(int i, double t, double offset, double length, boolean reseek) {
        AudioInfo a = audioInfo(i);
        if (a == null) return i;
        return replaceAudio(i, new AudioCue(round2(Math.max(0.0, t)), a.sound(), a.volume(), a.fadeIn(), a.fadeOut(),
                round2(Math.max(0.0, length)), a.reverb(), round2(Math.max(0.0, offset))), reseek);
    }

    public static int setSubtitleTiming(int i, double t, double duration, boolean reseek) {
        SubtitleInfo sub = subtitleInfo(i);
        if (sub == null) return i;
        return replaceSubtitle(i, new Subtitle(round2(Math.max(0.0, t)), sub.speaker(), sub.text(), round2(Math.max(0.3, duration))), reseek);
    }

    /** Vuelve a calcular que tiene que estar sonando ahora (se usa al soltar un arrastre en el editor). */
    public static void refreshPlayback() { if (current != null) seek(elapsed()); }

    /** Parte un audio en dos en el instante "at". Devuelve el indice de la segunda parte, o -1 si el instante no cae dentro del audio. */
    public static int splitAudio(int i, double at) {
        AudioInfo a = audioInfo(i);
        if (a == null) return -1;
        double len = effectiveLength(current.audio.get(i));
        double local = at - a.t();
        if (local < 0.1 || local > len - 0.1) return -1;
        AudioCue first = new AudioCue(a.t(), a.sound(), a.volume(), a.fadeIn(), 0f, round2(local), a.reverb(), a.offset());
        double secondLength = a.length() > 0 ? round2(a.length() - local) : 0.0;
        AudioCue second = new AudioCue(round2(at), a.sound(), a.volume(), 0f, a.fadeOut(), secondLength, a.reverb(), round2(a.offset() + local));
        current.audio.set(i, first);
        current.audio.add(second);
        current.audio.sort(Comparator.comparingDouble(AudioCue::t));
        int index = current.audio.indexOf(second);
        seek(elapsed());
        return index;
    }

    /** Cuanto dura el audio en la linea de tiempo (para dibujarlo): lo recortado, o hasta el final del archivo. */
    public static double audioEffectiveLength(int i) {
        if (current == null || i < 0 || i >= current.audio.size()) return 0;
        return effectiveLength(current.audio.get(i));
    }

    private static double effectiveLength(AudioCue cue) {
        if (cue.length() > 0) return cue.length();
        double file = soundFileDuration(cue.sound());
        if (file > 0) return Math.max(0.1, file - cue.offset());
        if (current != null && cue.sound().contains(":music.")) return Math.max(0.1, current.duration - cue.t());
        return 2.0; // largo desconocido: solo para dibujarlo
    }

    /** Duracion en segundos del archivo .ogg de un evento (-1 si no se pudo leer). */
    public static double soundFileDuration(String eventId) {
        Double cached = FILE_DURATION_CACHE.get(eventId);
        if (cached != null) return cached;
        double seconds = -1;
        try {
            String ns = eventId.contains(":") ? eventId.substring(0, eventId.indexOf(':')) : "minecraft";
            String key = eventId.substring(eventId.indexOf(':') + 1);
            var resources = Minecraft.getInstance().getResourceManager();
            var json = resources.getResource(Identifier.fromNamespaceAndPath(ns, "sounds.json"));
            String fileName = null;
            if (json.isPresent()) {
                try (Reader reader = json.get().openAsReader()) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    JsonObject event = root.getAsJsonObject(key);
                    if (event != null && event.has("sounds") && event.getAsJsonArray("sounds").size() > 0) {
                        JsonElement first = event.getAsJsonArray("sounds").get(0);
                        fileName = first.isJsonObject() ? first.getAsJsonObject().get("name").getAsString() : first.getAsString();
                    }
                }
            }
            if (fileName != null) {
                Identifier file = fileName.contains(":") ? Identifier.parse(fileName) : Identifier.fromNamespaceAndPath(ns, fileName);
                var ogg = resources.getResource(Identifier.fromNamespaceAndPath(file.getNamespace(), "sounds/" + file.getPath() + ".ogg"));
                if (ogg.isPresent()) {
                    byte[] data;
                    try (java.io.InputStream in = ogg.get().open()) { data = in.readAllBytes(); }
                    seconds = oggDuration(data);
                }
            }
        } catch (Exception ignored) { }
        FILE_DURATION_CACHE.put(eventId, seconds);
        return seconds;
    }

    private static final Map<String, Double> FILE_DURATION_CACHE = new HashMap<>();

    /** Duracion de un OGG Vorbis: la frecuencia sale de la cabecera y los samples totales de la ultima pagina. */
    private static double oggDuration(byte[] d) {
        if (d.length < 64 || d[0] != 'O' || d[1] != 'g' || d[2] != 'g' || d[3] != 'S') return -1;
        int p = 27 + (d[26] & 255);
        if (p + 16 > d.length || d[p] != 1) return -1;
        int rate = (d[p + 12] & 255) | ((d[p + 13] & 255) << 8) | ((d[p + 14] & 255) << 16) | ((d[p + 15] & 255) << 24);
        if (rate <= 0) return -1;
        for (int i = d.length - 14; i >= 0; i--) {
            if (d[i] == 'O' && d[i + 1] == 'g' && d[i + 2] == 'g' && d[i + 3] == 'S') {
                long granule = 0;
                for (int k = 7; k >= 0; k--) granule = (granule << 8) | (d[i + 6 + k] & 255);
                if (granule > 0) return granule / (double) rate;
            }
        }
        return -1;
    }

    /** Sonidos disponibles: los eventos "music.*", "fx.*" y "dialog.*" del sounds.json del mod. */
    public static List<String> availableSounds() {
        List<String> ids = new ArrayList<>();
        STREAMED_CACHE.clear();
        try {
            var resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath("enzoland-5-mod", "sounds.json"));
            if (resource.isPresent()) {
                try (Reader reader = resource.get().openAsReader()) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    for (String key : root.keySet()) {
                        if (key.startsWith("music.") || key.startsWith("fx.") || key.startsWith("dialog.")) {
                            ids.add("enzoland-5-mod:" + key);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        Collections.sort(ids);
        return ids;
    }

    public static void playSound(String id, float volume) {
        playCue(new AudioCue(0, id, volume, 0f, 0f, 0.0, 0f, 0.0), true, 0.0);
    }

    public static void previewSound(String id, float volume) { playSound(id, volume); }

    /** Prueba una marca de audio con su volumen, fades, duracion y reverb. */
    public static void previewAudio(int i) {
        AudioInfo a = audioInfo(i);
        if (a == null) return;
        stopPreviews();
        playCue(new AudioCue(a.t(), a.sound(), a.volume(), a.fadeIn(), a.fadeOut(), a.length(), a.reverb(), a.offset()), true, 0.0);
    }

    /** True si el evento esta marcado con "stream": true en sounds.json (el reverb solo funciona con sonidos en streaming). */
    public static boolean isStreamed(String id) {
        Boolean cached = STREAMED_CACHE.get(id);
        if (cached != null) return cached;
        boolean streamed = false;
        try {
            var resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath("enzoland-5-mod", "sounds.json"));
            if (resource.isPresent()) {
                try (Reader reader = resource.get().openAsReader()) {
                    JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                    JsonObject event = root.getAsJsonObject(id.substring(id.indexOf(':') + 1));
                    if (event != null && event.has("sounds")) {
                        for (JsonElement el : event.getAsJsonArray("sounds")) {
                            if (el.isJsonObject() && el.getAsJsonObject().has("stream")
                                    && el.getAsJsonObject().get("stream").getAsBoolean()) streamed = true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        STREAMED_CACHE.put(id, streamed);
        return streamed;
    }

    private static final Map<String, Boolean> STREAMED_CACHE = new HashMap<>();
    private static float pendingStreamReverb = 0f;
    private static double pendingStreamOffset = 0.0;

    /** Lo llama SoundBufferLibraryMixin: devuelve el reverb del sonido que se esta por reproducir (y lo apaga). */
    public static float consumeStreamReverb() {
        float v = pendingStreamReverb;
        pendingStreamReverb = 0f;
        return v;
    }

    /** Lo llama SoundBufferLibraryMixin: desde que segundo del archivo tiene que empezar el sonido que se esta por reproducir (y lo apaga). */
    public static double consumeStreamOffset() {
        double v = pendingStreamOffset;
        pendingStreamOffset = 0.0;
        return v;
    }

    /** Lo llama SoundBufferLibraryMixin: recorta el inicio del stream y le agrega el reverb. */
    public static AudioStream wrapStream(AudioStream stream, float reverb, double offsetSeconds) { return new ReverbStream(stream, reverb, offsetSeconds); }
    private static final List<ActiveCue> activeCues = new ArrayList<>();

    private static final class ActiveCue {
        final CueSound sound;
        final AudioCue cue;
        final boolean preview;
        final long startNanos = System.nanoTime();
        final double startLocal;

        ActiveCue(CueSound sound, AudioCue cue, boolean preview, double startLocal) {
            this.sound = sound;
            this.cue = cue;
            this.preview = preview;
            this.startLocal = startLocal;
        }
    }

    /** Cuando termina el sonido (para calcular el fade out), o -1 si no se sabe: lo recortado, el final del archivo o, en la musica, el final de la escena. */
    private static double cueLength(AudioCue cue, boolean preview) {
        if (cue.length() > 0) return cue.length();
        double file = soundFileDuration(cue.sound());
        if (file > 0) return Math.max(0.0, file - cue.offset());
        if (!preview && current != null && cue.sound().contains(":music.")) return Math.max(0.0, current.duration - cue.t());
        return -1;
    }

    private static float smooth(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return (float) (x * x * (3 - 2 * x));
    }

    /** Multiplicador de volumen por los fades, segun los segundos transcurridos desde que arranco el sonido. */
    private static float cueGain(AudioCue cue, double local, double total) {
        float in = cue.fadeIn() > 0 ? smooth(local / cue.fadeIn()) : 1f;
        float out = (cue.fadeOut() > 0 && total > 0) ? smooth((total - local) / cue.fadeOut()) : 1f;
        return in * out;
    }

    /** Reproduce un audio. startLocal = segundos desde su inicio (para retomarlo a mitad al saltar en la linea de tiempo). */
    private static void playCue(AudioCue cue, boolean preview, double startLocal) {
        Minecraft mc = Minecraft.getInstance();
        try {
            SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.parse(cue.sound()));
            boolean music = cue.sound().contains(":music.");
            CueSound instance = new CueSound(event, music ? SoundSource.MUSIC : SoundSource.MASTER);
            instance.setVol(cue.volume() * cueGain(cue, startLocal, cueLength(cue, preview)));
            // El mixin SoundBufferLibraryMixin lee estos valores cuando el motor pide el stream de este sonido (en la misma llamada).
            pendingStreamReverb = cue.reverb();
            pendingStreamOffset = cue.offset() + startLocal;
            try {
                mc.getSoundManager().play(instance);
            } finally {
                pendingStreamReverb = 0f;
                pendingStreamOffset = 0.0;
            }
            activeSounds.add(instance);
            activeCues.add(new ActiveCue(instance, cue, preview, startLocal));
            if (preview) {
                Sound resolved = instance.getSound();
                say("Audio: " + cue.sound() + " -> " + (resolved == null ? "sin resolver" : resolved.getPath())
                        + " (vol " + String.format(java.util.Locale.ROOT, "%.2f", cue.volume()) + ")");
            }
        } catch (Exception e) {
            say("No se pudo reproducir " + cue.sound() + ": " + e.getMessage());
        }
    }

    /** Retoma los audios que ya deberian estar sonando en el instante t (al saltar o al reanudar con el cursor en medio de un audio). */
    private static void resumeCuesAt(double t) {
        if (current == null) return;
        for (int i = 0; i < current.audio.size(); i++) {
            AudioCue cue = current.audio.get(i);
            if (cue.t() > t) continue;
            double local = t - cue.t();
            double len = cueLength(cue, false);
            if (len > 0 ? local < len - 0.05 : local < 0.05) playCue(cue, false, local);
        }
    }

    /** Aplica los fades al volumen de los sonidos que estan sonando y corta los que llegaron al final de su recorte. */
    private static void updateSounds(double t) {
        if (activeCues.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Iterator<ActiveCue> it = activeCues.iterator();
        while (it.hasNext()) {
            ActiveCue a = it.next();
            double local = a.preview ? a.startLocal + (System.nanoTime() - a.startNanos) / 1e9 : t - a.cue.t();
            double fadeEnd = cueLength(a.cue, a.preview);
            if (a.cue.length() > 0 && local >= a.cue.length()) {
                a.sound.stopNow();
                mc.getSoundManager().stop(a.sound);
                activeSounds.remove(a.sound);
                it.remove();
                continue;
            }
            a.sound.setVol(a.cue.volume() * cueGain(a.cue, local, fadeEnd));
        }
    }

    private static void stopPreviews() {
        Minecraft mc = Minecraft.getInstance();
        Iterator<ActiveCue> it = activeCues.iterator();
        while (it.hasNext()) {
            ActiveCue a = it.next();
            if (!a.preview) continue;
            a.sound.stopNow();
            mc.getSoundManager().stop(a.sound);
            activeSounds.remove(a.sound);
            it.remove();
        }
    }

    private static void stopSounds() {
        Minecraft mc = Minecraft.getInstance();
        for (SoundInstance instance : activeSounds) mc.getSoundManager().stop(instance);
        activeSounds.clear();
        activeCues.clear();
    }

    /**
     * Sonido con volumen modificable en vivo (para los fades). Es "tickable": el motor de sonido solo vuelve a leer el volumen
     * de las instancias que lo son.
     */
    private static final class CueSound extends AbstractSoundInstance implements TickableSoundInstance {
        private boolean stopped = false;

        CueSound(SoundEvent event, SoundSource source) {
            super(event, source, RandomSource.create());
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.relative = true;
        }

        void setVol(float v) { this.volume = v; }

        void stopNow() { this.stopped = true; }

        /** Con fade in el sonido arranca en volumen 0: sin esto el motor de sonido lo descarta y nunca suena. */
        @Override
        public boolean canStartSilent() { return true; }

        @Override
        public boolean isStopped() { return stopped; }

        @Override
        public void tick() { }
    }

    /** Reverb (tipo Freeverb) aplicado al audio decodificado de un stream de 16 bits; al terminar el sonido deja sonar la cola. */
    private static final class ReverbStream implements AudioStream {
        private final AudioStream source;
        private final AudioFormat format;
        private final boolean supported;
        private final int channels;
        private final float wet, dry;
        private final ReverbChannel left, right;
        private boolean sourceDone = false;
        private int tailFramesLeft;
        private long skipBytesLeft;
        private final boolean fx;

        ReverbStream(AudioStream source, float reverb, double offsetSeconds) {
            this.source = source;
            this.format = source.getFormat();
            this.channels = format.getChannels();
            this.supported = format.getSampleSizeInBits() == 16 && !format.isBigEndian()
                    && format.getEncoding() == AudioFormat.Encoding.PCM_SIGNED && (channels == 1 || channels == 2);
            this.wet = reverb * 1.2f;
            this.dry = 1.0f - 0.3f * reverb;
            float rate = format.getSampleRate();
            float feedback = 0.70f + 0.18f * reverb;
            this.left = new ReverbChannel(rate, 0, feedback, 0.4f);
            this.right = new ReverbChannel(rate, 23, feedback, 0.4f);
            this.tailFramesLeft = (int) (rate * (0.8f + 3.2f * reverb));
            this.fx = supported && reverb > 0.01f;
            int frameBytes = Math.max(1, format.getSampleSizeInBits() / 8) * Math.max(1, channels);
            this.skipBytesLeft = offsetSeconds > 0 ? (long) (offsetSeconds * rate) * frameBytes : 0;
        }

        @Override public AudioFormat getFormat() { return format; }

        private static float sample(ByteBuffer b, int index) {
            return (short) ((b.get(index) & 0xFF) | (b.get(index + 1) << 8)) / 32768f;
        }

        private static void put(ByteBuffer out, float v) {
            int s = Math.round(Math.max(-1f, Math.min(1f, v)) * 32767f);
            out.put((byte) (s & 255));
            out.put((byte) ((s >> 8) & 255));
        }

        @Override
        public ByteBuffer read(int size) throws java.io.IOException {
            while (skipBytesLeft > 0) { // recorte del inicio: se descarta el audio hasta el punto donde tiene que empezar
                ByteBuffer skipped = source.read((int) Math.min(skipBytesLeft, 65536));
                if (skipped == null || !skipped.hasRemaining()) {
                    sourceDone = true;
                    skipBytesLeft = 0;
                    break;
                }
                skipBytesLeft -= skipped.remaining();
            }
            if (!fx) return source.read(size);
            ByteBuffer in = null;
            if (!sourceDone) {
                in = source.read(size);
                if (in == null || !in.hasRemaining()) {
                    sourceDone = true;
                    in = null;
                }
            }
            int frameSize = 2 * channels;
            int frames;
            if (in != null) {
                frames = in.remaining() / frameSize;
            } else {
                frames = Math.min(size / frameSize, tailFramesLeft);
                tailFramesLeft -= Math.max(0, frames);
                if (frames <= 0) return BufferUtils.createByteBuffer(0);
            }
            ByteBuffer out = BufferUtils.createByteBuffer(frames * frameSize);
            int base = in != null ? in.position() : 0;
            for (int f = 0; f < frames; f++) {
                int at = base + f * frameSize;
                float l = in != null ? sample(in, at) : 0f;
                float r = channels == 2 ? (in != null ? sample(in, at + 2) : 0f) : l;
                float feed = (channels == 2 ? (l + r) * 0.5f : l) * 0.03f;
                put(out, l * dry + left.process(feed) * wet);
                if (channels == 2) put(out, r * dry + right.process(feed) * wet);
            }
            out.flip();
            return out;
        }

        @Override
        public void close() throws java.io.IOException { source.close(); }
    }

    private static final class ReverbChannel {
        private static final int[] COMB = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
        private static final int[] ALLPASS = {556, 441, 341, 225};
        private final float[][] combBuf = new float[COMB.length][];
        private final int[] combIdx = new int[COMB.length];
        private final float[] combStore = new float[COMB.length];
        private final float[][] apBuf = new float[ALLPASS.length][];
        private final int[] apIdx = new int[ALLPASS.length];
        private final float feedback, damp;

        ReverbChannel(float sampleRate, int spread, float feedback, float damp) {
            float k = sampleRate / 44100f;
            for (int i = 0; i < COMB.length; i++) combBuf[i] = new float[Math.max(8, Math.round((COMB[i] + spread) * k))];
            for (int i = 0; i < ALLPASS.length; i++) apBuf[i] = new float[Math.max(8, Math.round((ALLPASS[i] + spread) * k))];
            this.feedback = feedback;
            this.damp = damp;
        }

        float process(float input) {
            float out = 0f;
            for (int i = 0; i < COMB.length; i++) {
                float[] b = combBuf[i];
                int idx = combIdx[i];
                float y = b[idx];
                combStore[i] = y * (1f - damp) + combStore[i] * damp;
                b[idx] = input + combStore[i] * feedback;
                if (++idx >= b.length) idx = 0;
                combIdx[i] = idx;
                out += y;
            }
            for (int i = 0; i < ALLPASS.length; i++) {
                float[] b = apBuf[i];
                int idx = apIdx[i];
                float bufOut = b[idx];
                float o = -out + bufOut;
                b[idx] = out + bufOut * 0.5f;
                if (++idx >= b.length) idx = 0;
                apIdx[i] = idx;
                out = o;
            }
            return out;
        }
    }

    // ------------------------------------------------------------ ojos (pestaneo, pupilas, parpados)
    // Cada skin con ojos tiene un atlas <skin>_eyes.png: 7 cuadros de 8x8 en fila, que reemplazan la cara:
    //   0 abiertos | 1 entornados | 2 cerrados | 3 pupilas a la izquierda | 4 a la derecha | 5 arriba | 6 abajo
    // (izquierda y derecha son las de la imagen, tal como se ve la cara de frente).
    private static final int EYE_FRAMES = 7;
    private static final String[] LOOKS = {"front", "left", "right", "up", "down", "camera"};
    private static final String[] LIDS = {"open", "half", "closed"};
    private static final Map<String, Identifier[]> EYE_CACHE = new HashMap<>();

    public record EyeInfo(boolean on, boolean blink, boolean atlas, String look, String lids, String atlasName, boolean selection) {}

    private static Identifier skinTextureId(ActorDef def) {
        if (def == null || def.skin() == null || "player".equals(def.type())) return null;
        String s = def.skin();
        return s.contains(":") ? Identifier.parse(s) : Identifier.fromNamespaceAndPath("enzoland-5-mod", "npc/" + s);
    }

    private static Identifier textureFile(Identifier id, String suffix) {
        return id.withPath(path -> "textures/" + path + suffix + ".png");
    }

    private static String[] eyeStateAt(String id, double t) {
        String look = "front", lids = "open";
        List<EyeKey> keys = current.eyeKeys.get(id);
        if (keys != null) {
            for (EyeKey k : keys) {
                if (k.t() <= t) { look = k.look(); lids = k.lids(); }
                else break;
            }
        }
        return new String[]{look, lids};
    }

    public static EyeInfo eyeInfo(String id, double t) {
        if (current == null) return new EyeInfo(false, true, false, "front", "open", "", false);
        ActorDef def = current.defs.get(id);
        Identifier skin = skinTextureId(def);
        boolean atlas = skin != null
                && Minecraft.getInstance().getResourceManager().getResource(textureFile(skin, "_eyes")).isPresent();
        String atlasName = skin == null ? "(sin skin propia)" : skin.getPath().replace("npc/", "") + "_eyes.png";
        String[] state = eyeStateAt(id, t);
        return new EyeInfo(current.eyesOn.contains(id), !current.blinkOff.contains(id), atlas, state[0], state[1], atlasName,
                current.eyeSetups.containsKey(id));
    }

    public static void toggleEyes(String id) {
        if (current == null) return;
        if (!current.eyesOn.remove(id)) current.eyesOn.add(id);
        spawnActorEntity(id); // se vuelve a crear: asi recupera su skin original si se apagan los ojos
    }

    public static void toggleBlink(String id) {
        if (current == null) return;
        if (!current.blinkOff.remove(id)) current.blinkOff.add(id);
    }

    private static int indexIn(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return 0;
    }

    private static void setEyeKey(String id, double t, String look, String lids) {
        List<EyeKey> keys = current.eyeKeys.computeIfAbsent(id, k -> new ArrayList<>());
        for (int i = 0; i < keys.size(); i++) {
            if (Math.abs(keys.get(i).t() - t) < 0.05) {
                keys.set(i, new EyeKey(keys.get(i).t(), look, lids));
                return;
            }
        }
        keys.add(new EyeKey(round2(t), look, lids));
        keys.sort(Comparator.comparingDouble(EyeKey::t));
    }

    /** Cambia hacia donde miran los ojos desde el instante t: frente, izquierda, derecha, arriba, abajo, camara. */
    public static void cycleEyeLook(String id, double t) {
        if (current == null) return;
        String[] state = eyeStateAt(id, t);
        setEyeKey(id, t, LOOKS[(indexIn(LOOKS, state[0]) + 1) % LOOKS.length], state[1]);
    }

    /** Cambia los parpados desde el instante t: normales, entornados, cerrados. */
    public static void cycleEyeLids(String id, double t) {
        if (current == null) return;
        String[] state = eyeStateAt(id, t);
        setEyeKey(id, t, state[0], LIDS[(indexIn(LIDS, state[1]) + 1) % LIDS.length]);
    }

    public static void deleteEyeKeyNear(String id, double t) {
        if (current == null) return;
        List<EyeKey> keys = current.eyeKeys.get(id);
        if (keys == null) return;
        int best = -1;
        double bestDistance = 0.25;
        for (int i = 0; i < keys.size(); i++) {
            double d = Math.abs(keys.get(i).t() - t);
            if (d <= bestDistance) { bestDistance = d; best = i; }
        }
        if (best >= 0) keys.remove(best);
    }

    public static List<Double> eyeKeyTimes(String id) {
        List<Double> times = new ArrayList<>();
        if (current != null && current.eyeKeys.containsKey(id)) for (EyeKey k : current.eyeKeys.get(id)) times.add(k.t());
        return times;
    }

    /** Arma las 7 skins del actor: la skin original con la cara reemplazada por cada cuadro del atlas. */
    private static Identifier[] buildEyeFrames(ActorDef def) {
        Identifier skin = skinTextureId(def);
        if (skin == null) return null;
        String key = skin.toString();
        Identifier[] cached = EYE_CACHE.get(key);
        if (cached != null) return cached;

        Minecraft mc = Minecraft.getInstance();
        var baseResource = mc.getResourceManager().getResource(textureFile(skin, ""));
        var atlasResource = mc.getResourceManager().getResource(textureFile(skin, "_eyes"));
        if (baseResource.isEmpty() || atlasResource.isEmpty()) return null;

        try (InputStream baseIn = baseResource.get().open(); InputStream atlasIn = atlasResource.get().open()) {
            NativeImage base = NativeImage.read(baseIn);
            NativeImage atlas = NativeImage.read(atlasIn);
            int scale = Math.max(1, base.getWidth() / 64); // skins de mas resolucion: cada pixel de 64x64 vale "scale" pixeles
            int tile = 8 * scale;                           // la cara mide 8x8 y empieza en (8, 8)
            int available = Math.min(EYE_FRAMES, atlas.getWidth() / tile);
            Identifier[] ids = new Identifier[EYE_FRAMES];

            for (int f = 0; f < available; f++) {
                NativeImage composed = new NativeImage(base.getWidth(), base.getHeight(), false);
                for (int y = 0; y < base.getHeight(); y++) {
                    for (int x = 0; x < base.getWidth(); x++) composed.setPixel(x, y, base.getPixel(x, y));
                }
                for (int y = 0; y < tile; y++) {
                    for (int x = 0; x < tile; x++) {
                        int argb = atlas.getPixel(f * tile + x, y);
                        if (((argb >>> 24) & 0xFF) == 0) continue; // pixel transparente del atlas: se conserva el de la skin
                        composed.setPixel(tile + x, tile + y, argb);
                    }
                }
                String path = ("eyes/" + key.replace(':', '_').replace('/', '_') + "_" + f).toLowerCase(Locale.ROOT);
                Identifier id = Identifier.fromNamespaceAndPath("enzoland5-dynamic", path);
                DynamicTexture texture = new DynamicTexture(() -> id.toString(), composed);
                mc.getTextureManager().register(id, texture);
                ids[f] = id;
            }
            base.close();
            atlas.close();
            EYE_CACHE.put(key, ids);
            return ids;
        } catch (Exception e) {
            say("No se pudieron armar los ojos de la skin: " + e.getMessage());
            return null;
        }
    }

    /** Cuadro del atlas segun hacia donde mira: si es "camara", se calcula con la posicion de la camara. */
    private static int lookFrame(String look, Actor a) {
        switch (look) {
            case "left": return 3;
            case "right": return 4;
            case "up": return 5;
            case "down": return 6;
            case "camera": {
                Vec3 head = a.entity.position().add(0, 1.62 * current.scales.getOrDefault(a.id, 1.0f), 0);
                Vec3 cam = cameraPosition();
                double dx = cam.x - head.x, dy = cam.y - head.y, dz = cam.z - head.z;
                double relative = angleDiff(Math.toDegrees(Math.atan2(-dx, dz)), a.yaw); // + = la camara esta a la derecha del actor
                double pitch = Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                if (Math.abs(relative) > 25) return relative > 0 ? 3 : 4; // las pupilas van hacia su derecha = izquierda de la imagen
                if (pitch > 15) return 5;
                if (pitch < -15) return 6;
                return 0;
            }
            default: return 0;
        }
    }

    private static void updateEyes(Actor a, double t) {
        if (!current.eyesOn.contains(a.id)) return;
        if (!(a.entity instanceof ClientMannequin cm)) return;
        PlayerSkin now = cm.getSkin();
        if (now == ClientMannequin.DEFAULT_SKIN) return; // la skin propia todavia se esta resolviendo

        EyeSetup setup = current.eyeSetups.get(a.id);
        if (setup != null) { // pixeles elegidos en el editor: el pestaneo y la mirada se generan solos
            updateProceduralEyes(a, t, cm, now, setup);
            return;
        }

        if (a.eyeFrames == null) {
            if (a.eyesTried) return;
            a.eyesTried = true;
            a.eyeFrames = buildEyeFrames(current.defs.get(a.id));
            if (a.eyeFrames == null) return;
        }

        String[] state = eyeStateAt(a.id, t);
        long nowMs = System.currentTimeMillis();
        if (a.nextBlinkMs == 0) a.nextBlinkMs = nowMs + 2500 + (long) (Math.random() * 3500);
        if (!current.blinkOff.contains(a.id) && state[1].equals("open") && nowMs >= a.nextBlinkMs) {
            a.blinkStartMs = nowMs; // pestaneo: unos 240 ms (entornado, cerrado, entornado)
            a.nextBlinkMs = nowMs + 2500 + (long) (Math.random() * 3500);
        }
        long blinkElapsed = nowMs - a.blinkStartMs;
        boolean blinking = a.blinkStartMs != 0 && blinkElapsed < 240;

        int frame;
        if (state[1].equals("closed")) frame = 2;
        else if (state[1].equals("half")) frame = 1;
        else if (blinking) frame = (blinkElapsed < 60 || blinkElapsed >= 180) ? 1 : 2;
        else frame = lookFrame(state[0], a);

        if (frame == a.eyeFrame) return;
        Identifier id = a.eyeFrames[frame] != null ? a.eyeFrames[frame] : a.eyeFrames[0];
        if (id == null) return;
        ((ClientMannequinAccessor) (Object) cm).invokeSetSkin(
                new PlayerSkin(new ClientAsset.ResourceTexture(id, id), now.cape(), now.elytra(), now.model(), false));
        a.eyeFrame = frame;
    }

    // ------------------------------------------------------------ ojos a partir de los pixeles elegidos
    private static final class EyeSetup {
        final List<int[]> area;   // pixeles de la cara (de cada ojo) donde pueden verse los parpados y la pupila
        final List<int[]> pupil;  // pixeles de la pupila
        final int lid;            // color del parpado en RGB (-1 = automatico: el tono de piel)
        final float pupilScale;   // tamano de la pupila al moverse (1.0 = igual que la elegida, 0.5 = la mitad)
        final int sig;

        EyeSetup(List<int[]> area, List<int[]> pupil, int lid, float pupilScale) {
            this.area = area;
            this.pupil = pupil;
            this.lid = lid;
            this.pupilScale = pupilScale;
            int h = 17 * lid + Float.floatToIntBits(pupilScale);
            for (int[] p : area) h = h * 31 + p[0] * 131 + p[1];
            for (int[] p : pupil) h = h * 37 + p[0] * 151 + p[1] + 7;
            this.sig = h;
        }
    }

    private record FaceBase(NativeImage image, int tile) {}

    public record FaceData(int size, int[] pixels) {}

    public record EyeSelection(List<int[]> area, List<int[]> pupil, int lid, float pupilScale) {}

    private static final Map<String, FaceBase> BASE_CACHE = new HashMap<>();
    private static final Map<String, Identifier> PROC_CACHE = new HashMap<>();
    private static int procCounter = 0;

    private static List<int[]> readPoints(JsonArray array) {
        List<int[]> list = new ArrayList<>();
        for (JsonElement el : array) {
            JsonArray pair = el.getAsJsonArray();
            list.add(new int[]{pair.get(0).getAsInt(), pair.get(1).getAsInt()});
        }
        return list;
    }

    private static JsonArray pointsToJson(List<int[]> points) {
        JsonArray array = new JsonArray();
        for (int[] p : points) {
            JsonArray pair = new JsonArray();
            pair.add(p[0]);
            pair.add(p[1]);
            array.add(pair);
        }
        return array;
    }

    private record SkinSource(Identifier key, FaceBase base) {}

    private static NativeImage readResourceImage(Identifier path) {
        var resource = Minecraft.getInstance().getResourceManager().getResource(path);
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open()) {
            return NativeImage.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    /** Pixeles de la skin de un jugador real (la que tiene cargada el juego), o null si no se puede leer. */
    private static NativeImage readPlayerSkinImage(UUID uuid) {
        Minecraft mc = Minecraft.getInstance();
        PlayerSkin skin = null;
        if (mc.level != null && mc.level.getPlayerByUUID(uuid) instanceof AbstractClientPlayer player) skin = player.getSkin();
        if (skin == null) skin = FeaturedPlayers.cachedSkin(uuid);
        if (skin == null) return null;
        Identifier path = skin.body().texturePath();
        try {
            AbstractTexture texture = mc.getTextureManager().getTexture(path);
            if (texture instanceof DynamicTexture dynamic && dynamic.getPixels() != null) {
                NativeImage source = dynamic.getPixels();
                NativeImage copy = new NativeImage(source.getWidth(), source.getHeight(), false);
                copy.copyFrom(source);
                return copy;
            }
        } catch (Exception ignored) { }
        return readResourceImage(path); // skins por defecto (Steve, Alex...) que vienen en los recursos del juego
    }

    /** Skin de la que salen los ojos de un actor: la del NPC, o la del jugador real que ocupa su puesto. */
    private static SkinSource skinSourceOf(String actorId) {
        if (current == null) return null;
        ActorDef def = current.defs.get(actorId);
        if (def != null && "player".equals(def.type())) {
            UUID uuid = null;
            for (Actor a : actors) if (a.id.equals(actorId)) uuid = a.playerUuid;
            if (uuid == null) return null;
            Identifier key = Identifier.fromNamespaceAndPath("enzoland5-dynamic", "player/" + uuid);
            FaceBase base = BASE_CACHE.get(key.toString());
            if (base == null) {
                NativeImage image = readPlayerSkinImage(uuid);
                if (image == null) return null;
                base = new FaceBase(image, 8 * Math.max(1, image.getWidth() / 64));
                BASE_CACHE.put(key.toString(), base);
            }
            return new SkinSource(key, base);
        }
        Identifier skin = skinTextureId(def);
        if (skin == null) return null;
        FaceBase base = faceBase(skin);
        return base == null ? null : new SkinSource(skin, base);
    }

    private static FaceBase faceBase(Identifier skin) {
        String key = skin.toString();
        FaceBase cached = BASE_CACHE.get(key);
        if (cached != null) return cached;
        var resource = Minecraft.getInstance().getResourceManager().getResource(textureFile(skin, ""));
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open()) {
            NativeImage image = NativeImage.read(in);
            FaceBase base = new FaceBase(image, 8 * Math.max(1, image.getWidth() / 64)); // la cara mide 8x8 (por la escala de la skin)
            BASE_CACHE.put(key, base);
            return base;
        } catch (Exception e) {
            say("No se pudo leer la skin: " + e.getMessage());
            return null;
        }
    }

    /** La cara de la skin del actor (para elegir los pixeles de los ojos en el editor), o null si no tiene skin propia. */
    public static FaceData loadFace(String actorId) {
        if (current == null) return null;
        SkinSource source = skinSourceOf(actorId);
        FaceBase base = source == null ? null : source.base();
        NativeImage fallback = null;
        if (base == null) {
            ActorDef def = current.defs.get(actorId);
            if (def != null && "player".equals(def.type())) {
                // no se pudo leer la skin del jugador: se muestra la de Steve como referencia
                fallback = readResourceImage(Identifier.parse("minecraft:textures/entity/player/wide/steve.png"));
                if (fallback != null) {
                    say("No se pudo leer la skin de ese jugador: se muestra la de Steve como referencia.");
                    base = new FaceBase(fallback, 8 * Math.max(1, fallback.getWidth() / 64));
                }
            }
        }
        if (base == null) return null;
        int tile = base.tile();
        int[] pixels = new int[tile * tile];
        for (int y = 0; y < tile; y++) {
            for (int x = 0; x < tile; x++) pixels[y * tile + x] = base.image().getPixel(tile + x, tile + y);
        }
        if (fallback != null) fallback.close();
        return new FaceData(tile, pixels);
    }

    public static EyeSelection eyeSelection(String actorId) {
        EyeSetup setup = current == null ? null : current.eyeSetups.get(actorId);
        if (setup == null) return new EyeSelection(new ArrayList<>(), new ArrayList<>(), -1, 0.6f);
        return new EyeSelection(new ArrayList<>(setup.area), new ArrayList<>(setup.pupil), setup.lid, setup.pupilScale);
    }

    public static void setEyeSelection(String actorId, List<int[]> area, List<int[]> pupil, int lid, float pupilScale) {
        if (current == null) return;
        if (area.isEmpty()) current.eyeSetups.remove(actorId);
        else current.eyeSetups.put(actorId, new EyeSetup(area, pupil, lid, pupilScale));
        for (Actor a : actors) if (a.id.equals(actorId)) a.procLid = -1; // fuerza a recalcular los ojos
    }

    private static int argbDistance(int a, int b) {
        return Math.abs(((a >> 16) & 255) - ((b >> 16) & 255)) + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
    }

    private static double luminance(int argb) {
        return 0.299 * ((argb >> 16) & 255) + 0.587 * ((argb >> 8) & 255) + 0.114 * (argb & 255);
    }

    private static int darkenArgb(int argb, float f) {
        int r = (int) (((argb >> 16) & 255) * f), g = (int) (((argb >> 8) & 255) * f), b = (int) ((argb & 255) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int mostCommon(List<Integer> colors, int fallback) {
        Map<Integer, Integer> counts = new HashMap<>();
        int best = fallback, bestCount = 0;
        for (int c : colors) {
            int n = counts.merge(c, 1, Integer::sum);
            if (n > bestCount) { bestCount = n; best = c; }
        }
        return best;
    }

    /** Grupos de pixeles conectados (4 vecinos) dentro de una mascara. Devuelve listas de indices y * n + x. */
    private static List<List<Integer>> clustersOf(boolean[] mask, int n) {
        List<List<Integer>> result = new ArrayList<>();
        boolean[] seen = new boolean[n * n];
        for (int start = 0; start < n * n; start++) {
            if (!mask[start] || seen[start]) continue;
            List<Integer> cells = new ArrayList<>();
            Deque<Integer> stack = new ArrayDeque<>();
            stack.push(start);
            seen[start] = true;
            while (!stack.isEmpty()) {
                int c = stack.pop();
                cells.add(c);
                int x = c % n, y = c / n;
                int[][] next = {{x + 1, y}, {x - 1, y}, {x, y + 1}, {x, y - 1}};
                for (int[] q : next) {
                    if (q[0] < 0 || q[1] < 0 || q[0] >= n || q[1] >= n) continue;
                    int i = q[1] * n + q[0];
                    if (mask[i] && !seen[i]) { seen[i] = true; stack.push(i); }
                }
            }
            result.add(cells);
        }
        return result;
    }

    /** Intenta adivinar los ojos de la cara (por color): devuelve [pixeles de ojo, pixeles de pupila]. Es solo un punto de partida. */
    public static List<List<int[]>> autoDetectEyes(int[] face, int n) {
        int s = Math.max(1, n / 8);
        List<Integer> lower = new ArrayList<>();
        for (int y = 4 * s; y < n; y++) for (int x = 0; x < n; x++) lower.add(face[y * n + x]);
        int skin = mostCommon(lower, face[n * n - 1]);

        boolean[] eye = new boolean[n * n];
        for (int y = 3 * s; y < 6 * s; y++) {
            for (int x = 0; x < n; x++) {
                int c = face[y * n + x];
                if (((c >>> 24) & 255) > 0 && argbDistance(c, skin) > 90) eye[y * n + x] = true;
            }
        }
        List<int[]> area = new ArrayList<>(), pupil = new ArrayList<>();
        for (List<Integer> cluster : clustersOf(eye, n)) {
            double min = 1e9, max = -1e9;
            for (int c : cluster) { double l = luminance(face[c]); min = Math.min(min, l); max = Math.max(max, l); }
            for (int c : cluster) {
                area.add(new int[]{c % n, c / n});
                if (max - min >= 40 && luminance(face[c]) <= (max + min) / 2) pupil.add(new int[]{c % n, c / n});
            }
        }
        return List.of(area, pupil);
    }

    private static boolean pupilFits(List<Integer> pupilCells, int sx, int sy, boolean[] inArea, int n) {
        for (int c : pupilCells) {
            int x = c % n + sx, y = c / n + sy;
            if (x < 0 || y < 0 || x >= n || y >= n || !inArea[y * n + x]) return false;
        }
        return true;
    }

    /** Factor de ampliacion de la cara: la cara se compone con al menos 32 x 32 pixeles, asi la pupila puede ser mas chica que un pixel de la skin. */
    public static int eyeUpscale(int n) { return Math.max(1, 32 / n); }

    private static void fillBlock(boolean[] mask, int[] point, int n, int u, int r) {
        if (point[0] < 0 || point[1] < 0 || point[0] >= n || point[1] >= n) return;
        for (int dy = 0; dy < u; dy++) {
            for (int dx = 0; dx < u; dx++) mask[(point[1] * u + dy) * r + point[0] * u + dx] = true;
        }
    }

    private static boolean shiftedFits(List<int[]> cells, int sx, int sy, boolean[] inArea, int r) {
        for (int[] q : cells) {
            int x = q[0] + sx, y = q[1] + sy;
            if (x < 0 || y < 0 || x >= r || y >= r || !inArea[y * r + x]) return false;
        }
        return true;
    }

    /** Cuanto se puede desplazar la pupila en una direccion sin salirse del ojo. */
    private static int maxRoom(List<int[]> cells, int dirX, int dirY, boolean[] inArea, int r) {
        int t = 0;
        while (t < r && shiftedFits(cells, dirX * (t + 1), dirY * (t + 1), inArea, r)) t++;
        return t;
    }

    /**
     * Compone la cara con los ojos en un estado: lidLevel de 0 (abiertos) a 4 (cerrados), qx de -2 a 2 y qy de -1 a 1
     * (hacia donde mira la pupila, en pixeles de la imagen). La cara se amplia (eyeUpscale) y la pupila se reduce
     * a pupilScale de su tamano, asi tiene lugar para moverse dentro del blanco del ojo. Devuelve (n * u) x (n * u) pixeles.
     */
    private static int[] composeFace(int[] face, int n, List<int[]> areaPts, List<int[]> pupilPts, int lidRgb,
                                     float pupilScale, int lidLevel, int qx, int qy) {
        int u = eyeUpscale(n);
        int r = n * u;
        int[] out = new int[r * r];
        for (int y = 0; y < r; y++) for (int x = 0; x < r; x++) out[y * r + x] = face[(y / u) * n + (x / u)];
        int[] big = out.clone();

        boolean[] areaN = new boolean[n * n];
        for (int[] pt : areaPts) if (pt[0] >= 0 && pt[1] >= 0 && pt[0] < n && pt[1] < n) areaN[pt[1] * n + pt[0]] = true;
        for (int[] pt : pupilPts) if (pt[0] >= 0 && pt[1] >= 0 && pt[0] < n && pt[1] < n) areaN[pt[1] * n + pt[0]] = true;
        List<Integer> outside = new ArrayList<>();
        for (int i = 0; i < n * n; i++) if (!areaN[i] && ((face[i] >>> 24) & 255) > 0) outside.add(face[i]);
        int lidColor = lidRgb >= 0 ? (0xFF000000 | lidRgb) : mostCommon(outside, 0xFFD2A57F);
        int lash = darkenArgb(lidColor, 0.65f);

        boolean[] inArea = new boolean[r * r];
        boolean[] isPupil = new boolean[r * r];
        for (int[] pt : areaPts) fillBlock(inArea, pt, n, u, r);
        for (int[] pt : pupilPts) {
            fillBlock(isPupil, pt, n, u, r);
            fillBlock(inArea, pt, n, u, r);
        }

        for (List<Integer> cluster : clustersOf(inArea, r)) {
            int minX = r, maxX = -1, minY = r, maxY = -1;
            List<Integer> pupilCells = new ArrayList<>(), others = new ArrayList<>();
            for (int c : cluster) {
                int x = c % r, y = c / r;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                if (isPupil[c]) pupilCells.add(c); else others.add(big[c]);
            }

            if (!pupilCells.isEmpty() && (qx != 0 || qy != 0 || pupilScale < 0.999f)) {
                int pMinX = r, pMaxX = -1, pMinY = r, pMaxY = -1;
                for (int c : pupilCells) {
                    int x = c % r, y = c / r;
                    pMinX = Math.min(pMinX, x); pMaxX = Math.max(pMaxX, x);
                    pMinY = Math.min(pMinY, y); pMaxY = Math.max(pMaxY, y);
                }
                double cx = (pMinX + pMaxX + 1) / 2.0, cy = (pMinY + pMaxY + 1) / 2.0;
                double halfW = (pMaxX - pMinX + 1) / 2.0, halfH = (pMaxY - pMinY + 1) / 2.0;

                // pupila reducida: cada pixel destino toma el color del pixel de la pupila original que le corresponde
                List<int[]> shrunk = new ArrayList<>();
                for (int y = (int) Math.floor(cy - halfH); y <= (int) Math.ceil(cy + halfH); y++) {
                    for (int x = (int) Math.floor(cx - halfW); x <= (int) Math.ceil(cx + halfW); x++) {
                        int ox = (int) Math.floor(cx + (x + 0.5 - cx) / pupilScale);
                        int oy = (int) Math.floor(cy + (y + 0.5 - cy) / pupilScale);
                        if (ox < 0 || oy < 0 || ox >= r || oy >= r || !isPupil[oy * r + ox]) continue;
                        shrunk.add(new int[]{x, y, big[oy * r + ox]});
                    }
                }

                int roomLeft = maxRoom(shrunk, -1, 0, inArea, r), roomRight = maxRoom(shrunk, 1, 0, inArea, r);
                int roomUp = maxRoom(shrunk, 0, -1, inArea, r), roomDown = maxRoom(shrunk, 0, 1, inArea, r);
                int sx = qx < 0 ? -(int) Math.round(-qx / 2.0 * roomLeft) : (int) Math.round(qx / 2.0 * roomRight);
                int sy = qy < 0 ? -roomUp : (qy > 0 ? roomDown : 0);
                while ((sx != 0 || sy != 0) && !shiftedFits(shrunk, sx, sy, inArea, r)) {
                    if (Math.abs(sx) >= Math.abs(sy)) sx -= Integer.signum(sx);
                    else sy -= Integer.signum(sy);
                }

                int sclera = mostCommon(others, lidColor);
                for (int c : pupilCells) out[c] = sclera;
                for (int[] q : shrunk) {
                    int x = q[0] + sx, y = q[1] + sy;
                    if (x >= 0 && y >= 0 && x < r && y < r && inArea[y * r + x]) out[y * r + x] = q[2];
                }
            }

            int cover = (int) Math.round(lidLevel / 4.0 * (maxY - minY + 1));
            if (cover > 0) {
                for (int c : cluster) if (c / r < minY + cover) out[c] = lidColor;
                for (int c : cluster) if (c / r == minY + cover - 1) out[c] = lash;
            }
        }
        return out;
    }

    /** Vista previa para el editor de pixeles: devuelve (n * eyeUpscale) al cuadrado pixeles. */
    public static int[] previewEyes(int[] face, int n, List<int[]> area, List<int[]> pupil, int lid, float pupilScale,
                                    int lidLevel, int qx, int qy) {
        return composeFace(face, n, area, pupil, lid, pupilScale, lidLevel, qx, qy);
    }

    private static Identifier procFrame(Identifier skin, FaceBase base, EyeSetup setup, int lidLevel, int qx, int qy) {
        String key = skin + "|" + setup.sig + "|" + lidLevel + "|" + qx + "|" + qy;
        Identifier cached = PROC_CACHE.get(key);
        if (cached != null) return cached;

        NativeImage src = base.image();
        int tile = base.tile();
        int u = eyeUpscale(tile);
        int r = tile * u;
        int[] face = new int[tile * tile];
        for (int y = 0; y < tile; y++) for (int x = 0; x < tile; x++) face[y * tile + x] = src.getPixel(tile + x, tile + y);
        int[] composedFace = composeFace(face, tile, setup.area, setup.pupil, setup.lid, setup.pupilScale, lidLevel, qx, qy);

        // La skin completa se amplia u veces (cada pixel pasa a ser un bloque) para que la cara tenga lugar para detalles mas chicos.
        NativeImage composed = new NativeImage(src.getWidth() * u, src.getHeight() * u, false);
        for (int y = 0; y < composed.getHeight(); y++) {
            for (int x = 0; x < composed.getWidth(); x++) composed.setPixel(x, y, src.getPixel(x / u, y / u));
        }
        for (int y = 0; y < r; y++) {
            for (int x = 0; x < r; x++) composed.setPixel(tile * u + x, tile * u + y, composedFace[y * r + x]);
        }

        Identifier id = Identifier.fromNamespaceAndPath("enzoland5-dynamic", "eyeproc/" + (procCounter++));
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> id.toString(), composed));
        PROC_CACHE.put(key, id);
        return id;
    }

    private static void releaseEyeTextures() {
        Minecraft mc = Minecraft.getInstance();
        for (Identifier id : PROC_CACHE.values()) {
            try { mc.getTextureManager().release(id); } catch (Exception ignored) {}
        }
        PROC_CACHE.clear();
        for (Identifier[] frames : EYE_CACHE.values()) {
            for (Identifier id : frames) {
                if (id == null) continue;
                try { mc.getTextureManager().release(id); } catch (Exception ignored) {}
            }
        }
        EYE_CACHE.clear();
        for (FaceBase base : BASE_CACHE.values()) {
            try { base.image().close(); } catch (Exception ignored) {}
        }
        BASE_CACHE.clear();
    }

    private static void updateProceduralEyes(Actor a, double t, ClientMannequin cm, PlayerSkin now, EyeSetup setup) {
        SkinSource source = skinSourceOf(a.id);
        if (source == null) return;
        Identifier skin = source.key();
        FaceBase base = source.base();

        String[] state = eyeStateAt(a.id, t);
        long nowMs = System.currentTimeMillis();
        if (a.nextBlinkMs == 0) a.nextBlinkMs = nowMs + 2500 + (long) (Math.random() * 3500);
        if (!current.blinkOff.contains(a.id) && state[1].equals("open") && nowMs >= a.nextBlinkMs) {
            a.blinkStartMs = nowMs;
            a.nextBlinkMs = nowMs + 2500 + (long) (Math.random() * 3500);
        }
        long blinkElapsed = nowMs - a.blinkStartMs;
        boolean blinking = a.blinkStartMs != 0 && blinkElapsed < 160;

        int lidLevel;
        if (state[1].equals("closed")) lidLevel = 4;
        else if (state[1].equals("half")) lidLevel = 2;
        else if (blinking) lidLevel = blinkElapsed < 40 ? 2 : (blinkElapsed < 120 ? 4 : 2);
        else lidLevel = 0;

        int qx = 0, qy = 0;
        switch (state[0]) {
            case "left" -> qx = -2;
            case "right" -> qx = 2;
            case "up" -> qy = -1;
            case "down" -> qy = 1;
            case "camera" -> {
                Vec3 head = a.entity.position().add(0, 1.62 * current.scales.getOrDefault(a.id, 1.0f), 0);
                Vec3 cam = cameraPosition();
                double dx = cam.x - head.x, dy = cam.y - head.y, dz = cam.z - head.z;
                double relative = angleDiff(Math.toDegrees(Math.atan2(-dx, dz)), a.yaw); // + = la camara esta a la derecha del actor
                double pitch = Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                float fx = (float) (-relative / 15.0); // la derecha del actor es la izquierda de la imagen
                float fy = (float) (-pitch / 12.0);
                if (Math.abs(fx - a.eyeFx) > 0.6f) a.eyeFx = fx; // con histeresis: no tiembla en los limites
                if (Math.abs(fy - a.eyeFy) > 0.6f) a.eyeFy = fy;
                qx = Math.max(-2, Math.min(2, Math.round(a.eyeFx)));
                qy = Math.max(-1, Math.min(1, Math.round(a.eyeFy)));
            }
            default -> { }
        }

        if (lidLevel == a.procLid && qx == a.procQx && qy == a.procQy) return;
        Identifier id = procFrame(skin, base, setup, lidLevel, qx, qy);
        if (id == null) return;
        ((ClientMannequinAccessor) (Object) cm).invokeSetSkin(
                new PlayerSkin(new ClientAsset.ResourceTexture(id, id), now.cape(), now.elytra(), now.model(), false));
        a.procLid = lidLevel;
        a.procQx = qx;
        a.procQy = qy;
    }

    // ------------------------------------------------------------ poses de huesos
    public static final String[] POSE_BONES = {"head", "torso", "right_arm", "left_arm", "right_leg", "left_leg"};

    /** Suma giros y doblez a los huesos del actor por encima de su animacion (cabeza, torso, brazos, piernas). */
    private static final class PoseModifier extends AbstractModifier {
        private final Map<String, float[]> offsets = new HashMap<>();
        boolean suppressBase = false; // true = se ignora la animacion de base (el "stand") y queda solo la pose

        private static boolean reported = false;

        void clear() { offsets.clear(); }

        void set(String bone, float rx, float ry, float rz, float bend) {
            offsets.put(bone, new float[]{rx, ry, rz, bend});
        }

        @Override
        public PlayerAnimBone get3DTransform(PlayerAnimBone bone) {
            // Siempre se llama a la animacion de base: asi la libreria sigue "duena" del hueso y no entra el movimiento de Minecraft.
            // Con el stand desactivado se deja el hueso en cero y solo cuenta la pose.
            PlayerAnimBone result = super.get3DTransform(bone);
            if (suppressBase) {
                result.rotX = 0f;
                result.rotY = 0f;
                result.rotZ = 0f;
                result.bend = 0f;
            }
            float[] off = offsets.get(result.getName());
            if (off != null) {
                result.rotX += off[0];
                result.rotY += off[1];
                result.rotZ += off[2];
                result.bend += off[3];
            }
            if (!reported) {
                reported = true;
                System.out.println("[DEBUG] PoseModifier recibe huesos de tipo: " + result.getClass().getName());
            }
            return result;
        }
    }

    /** Engancha el modificador de pose a la capa de movimiento del actor (cuando PAL ya la creo). */
    private static void attachPose(Actor a) {
        if (a.poseAttached) return;
        AnimationController controller = Enzoland5MODClient.movementController(a.entity.getUUID());
        if (controller == null) return;
        controller.addModifier(a.pose, 0);
        a.poseAttached = true;
    }

    /** Calcula el valor (en grados) de un hueso en el instante t. Devuelve false si ese hueso no tiene claves. */
    private static boolean evalBone(List<BoneKey> all, String bone, double t, float[] out) {
        List<BoneKey> l = new ArrayList<>();
        for (BoneKey k : all) if (k.bone().equals(bone)) l.add(k);
        if (l.isEmpty()) return false;

        BoneKey first = l.get(0), last = l.get(l.size() - 1);
        BoneKey hold = t <= first.t() ? first : (t >= last.t() ? last : null);
        if (hold != null) {
            out[0] = hold.rx(); out[1] = hold.ry(); out[2] = hold.rz(); out[3] = hold.bend();
            return true;
        }
        for (int i = 0; i < l.size() - 1; i++) {
            BoneKey a = l.get(i), b = l.get(i + 1);
            if (t >= a.t() && t < b.t()) {
                double u = (t - a.t()) / (b.t() - a.t());
                u = u * u * (3 - 2 * u); // suave
                out[0] = (float) (a.rx() + (b.rx() - a.rx()) * u);
                out[1] = (float) (a.ry() + (b.ry() - a.ry()) * u);
                out[2] = (float) (a.rz() + (b.rz() - a.rz()) * u);
                out[3] = (float) (a.bend() + (b.bend() - a.bend()) * u);
                return true;
            }
        }
        out[0] = last.rx(); out[1] = last.ry(); out[2] = last.rz(); out[3] = last.bend();
        return true;
    }

    private static void updatePose(Actor a, double t) {
        a.pose.clear();
        a.pose.suppressBase = current.idleOff.contains(a.id) && !a.moving; // stand desactivado: solo cuenta la pose
        List<BoneKey> keys = current.poses.get(a.id);
        if (keys == null || keys.isEmpty()) return;
        float[] v = new float[4];
        for (String bone : POSE_BONES) {
            if (evalBone(keys, bone, t, v)) {
                a.pose.set(bone, (float) Math.toRadians(v[0]), (float) Math.toRadians(v[1]),
                        (float) Math.toRadians(v[2]), (float) Math.toRadians(v[3]));
            }
        }
    }

    /** Pose (en grados, [x, y, z]) de un hueso del actor en el instante t. */
    public static float[] poseValueAt(String actorId, String bone, double t) {
        float[] out = new float[4];
        if (current == null) return out;
        List<BoneKey> keys = current.poses.get(actorId);
        if (keys != null) evalBone(keys, bone, t, out);
        return out;
    }

    public static List<Double> poseKeyTimes(String actorId) {
        List<Double> times = new ArrayList<>();
        if (current != null && current.poses.containsKey(actorId)) for (BoneKey k : current.poses.get(actorId)) times.add(k.t());
        return times;
    }

    /** Suma deltaDeg al eje (0 = X, 1 = Y, 2 = Z, 3 = doblez de codo o rodilla) de la pose del hueso en el instante t, creando la clave si hace falta. */
    public static void nudgePose(String actorId, String bone, double t, int axis, float deltaDeg) {
        if (current == null) return;
        float[] v = poseValueAt(actorId, bone, t);
        v[axis] += deltaDeg;
        List<BoneKey> keys = current.poses.computeIfAbsent(actorId, k -> new ArrayList<>());
        boolean replaced = false;
        for (int i = 0; i < keys.size(); i++) {
            BoneKey k = keys.get(i);
            if (k.bone().equals(bone) && Math.abs(k.t() - t) < 0.05) {
                keys.set(i, new BoneKey(k.t(), bone, v[0], v[1], v[2], v[3]));
                replaced = true;
                break;
            }
        }
        if (!replaced) keys.add(new BoneKey(round2(t), bone, v[0], v[1], v[2], v[3]));
        keys.sort(Comparator.comparingDouble(BoneKey::t));
    }

    public static void deletePoseKey(String actorId, String bone, double t) {
        if (current == null) return;
        List<BoneKey> keys = current.poses.get(actorId);
        if (keys == null) return;
        int best = -1;
        double bestDistance = 0.25;
        for (int i = 0; i < keys.size(); i++) {
            BoneKey k = keys.get(i);
            if (!k.bone().equals(bone)) continue;
            double d = Math.abs(k.t() - t);
            if (d <= bestDistance) { bestDistance = d; best = i; }
        }
        if (best >= 0) keys.remove(best);
    }

    public static void clearActorPose(String actorId) {
        if (current != null) current.poses.remove(actorId);
    }

    // ------------------------------------------------------------ animaciones (eventos) de los actores
    /** Nombres de las animaciones de Blockbench que hay en el mod (sin las de movimiento: stand, walk, run, shift). */
    public static List<String> availableAnimations() {
        Set<String> names = new TreeSet<>();
        try {
            var resources = Minecraft.getInstance().getResourceManager();
            for (String folder : new String[]{"player_animations", "animations"}) {
                Map<Identifier, Resource> found = resources.listResources(folder,
                        id -> id.getNamespace().equals("enzoland-5-mod") && id.getPath().endsWith(".json"));
                for (Resource resource : found.values()) {
                    try (Reader reader = resource.openAsReader()) {
                        JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                        if (root.has("animations")) names.addAll(root.getAsJsonObject("animations").keySet());
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        names.removeIf(n -> n.startsWith("walk") || n.startsWith("run") || n.startsWith("shift") || n.equals("stand"));
        return new ArrayList<>(names);
    }

    public static List<Double> actorEventTimes(String actorId) {
        List<Double> times = new ArrayList<>();
        if (current != null) for (Event ev : current.events) if (actorId.equals(ev.actor())) times.add(ev.t());
        return times;
    }

    /** Agrega un evento: el actor reproduce la animacion en el instante t. */
    public static void addEvent(String actorId, double t, String anim) {
        if (current == null) return;
        current.events.add(new Event(round2(t), actorId, anim));
        current.events.sort(Comparator.comparingDouble(Event::t));
        seek(elapsed()); // los indices de eventos cambiaron: se recalcula cuales ya se dispararon
    }

    public static void deleteEventNear(String actorId, double t) {
        if (current == null) return;
        int best = -1;
        double bestDistance = 0.25;
        for (int i = 0; i < current.events.size(); i++) {
            Event ev = current.events.get(i);
            if (!actorId.equals(ev.actor())) continue;
            double d = Math.abs(ev.t() - t);
            if (d <= bestDistance) { bestDistance = d; best = i; }
        }
        if (best >= 0) current.events.remove(best);
        seek(elapsed());
    }

    /** Dispara la animacion ahora mismo en el actor, para ver como queda. */
    public static void previewAnimation(String actorId, String anim) {
        for (Actor a : actors) {
            if (a.id.equals(actorId)) Enzoland5MODClient.triggerActionAnimation(a.entity.getUUID(), anim, false, 1.0f);
        }
    }

    // ------------------------------------------------------------ edicion de actores
    public record ActorInfo(String id, String type, int slot, String skin, String model, String mainHand, int keyCount, boolean idle, float scale) {}

    private static final String[] HANDS = {null, "minecraft:iron_sword", "minecraft:iron_axe", "minecraft:bow",
            "minecraft:shield", "minecraft:torch"};

    private static ActorDef defOf(String id) {
        ActorDef d = current.defs.get(id);
        return d != null ? d : new ActorDef(null, null, null, null, null, 0);
    }

    public static List<String> actorIds() {
        if (current == null) return List.of();
        for (String id : current.defs.keySet()) current.tracks.putIfAbsent(id, new ArrayList<>());
        return new ArrayList<>(current.tracks.keySet());
    }

    public static ActorInfo actorInfo(String id) {
        if (current == null || !current.tracks.containsKey(id)) return null;
        ActorDef d = defOf(id);
        return new ActorInfo(id, d.type() == null ? "npc" : d.type(), d.slot(), d.skin(),
                d.model() == null ? "slim" : d.model(), d.mainHand(), current.tracks.get(id).size(),
                !current.idleOff.contains(id), current.scales.getOrDefault(id, 1.0f));
    }

    public static List<Double> actorKeyTimes(String id) {
        List<Double> times = new ArrayList<>();
        if (current != null && current.tracks.containsKey(id)) for (PosKey k : current.tracks.get(id)) times.add(k.t());
        return times;
    }

    /** Nombres de las skins que hay en el mod: assets/enzoland-5-mod/textures/npc/*.png */
    public static List<String> availableSkins() {
        List<String> names = new ArrayList<>();
        try {
            Map<Identifier, Resource> found = Minecraft.getInstance().getResourceManager()
                    .listResources("textures/npc", id -> id.getPath().endsWith(".png"));
            for (Identifier id : found.keySet()) {
                if (!id.getNamespace().equals("enzoland-5-mod")) continue;
                String path = id.getPath(); // textures/npc/herrero.png
                names.add(path.substring("textures/npc/".length(), path.length() - 4));
            }
        } catch (Exception ignored) {}
        Collections.sort(names);
        return names;
    }

    private static void removeActorEntity(String id) {
        Iterator<Actor> it = actors.iterator();
        while (it.hasNext()) {
            Actor a = it.next();
            if (a.id.equals(id)) {
                a.entity.discard();
                it.remove();
            }
        }
    }

    /** Crea (o vuelve a crear) la entidad de un actor segun su definicion y su recorrido, ubicada en el instante actual. */
    private static void spawnActorEntity(String id) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || current == null) return;
        removeActorEntity(id);

        List<PosKey> keys = current.tracks.get(id);
        if (keys == null || keys.isEmpty()) return; // todavia sin posicion: no hay nada que dibujar

        ActorDef def = current.defs.get(id);
        UUID playerUuid = null;
        if (def != null && "player".equals(def.type())) {
            int index = def.slot() - 1;
            if (index < 0 || index >= currentGroup.size()) {
                say("Actor '" + id + "': no hay jugador para el puesto " + def.slot() + " (hay " + currentGroup.size() + ").");
                return;
            }
            playerUuid = currentGroup.get(index);
        }

        Mannequin m = EntityType.MANNEQUIN.create(level, EntitySpawnReason.COMMAND);
        if (m == null) return;
        m.setId(nextFakeId--);

        Actor actor = new Actor(id, m, keys);
        actor.playerUuid = playerUuid;
        double t = elapsed();
        Vec3 pos = evalPos(keys, t);
        Double keyYaw = evalYaw(keys, t);
        actor.lastPos = pos;
        actor.yaw = keyYaw != null ? keyYaw.floatValue() : yawFacingNextKey(keys);
        m.setPos(pos.x, pos.y, pos.z);
        applyYaw(actor);

        if (def != null) {
            giveItem(m, EquipmentSlot.MAINHAND, def.mainHand());
            giveItem(m, EquipmentSlot.OFFHAND, def.offHand());
            if (playerUuid != null) applyPlayerSkin(m, playerUuid);
            else applySkin(m, def);
        }
        applyScale(m, id);
        level.addEntity(m);
        actors.add(actor);
    }

    private static void setDef(String id, ActorDef d) {
        current.defs.put(id, d);
        spawnActorEntity(id); // se vuelve a crear para que tome la skin, el modelo o el item nuevo
    }

    /** type: "npc" (skin del mod) o "player" (skin de un jugador real). Devuelve el id del actor nuevo. */
    public static String addActor(String type) {
        if (current == null) return null;
        boolean player = "player".equals(type);
        String prefix = player ? "jugador" : "actor";
        int n = 1;
        String id;
        do {
            id = prefix + n++;
        } while (current.tracks.containsKey(id) || current.defs.containsKey(id));

        int slot = 0;
        if (player) {
            for (ActorDef d : current.defs.values()) if ("player".equals(d.type())) slot++;
            slot = Math.min(10, slot + 1);
        }
        current.defs.put(id, new ActorDef(null, null, null, null, player ? "player" : null, slot));
        current.tracks.put(id, new ArrayList<>());
        return id;
    }

    public static void deleteActor(String id) {
        if (current == null) return;
        removeActorEntity(id);
        current.defs.remove(id);
        current.tracks.remove(id);
        current.poses.remove(id);
        current.idleOff.remove(id);
        current.scales.remove(id);
        current.eyesOn.remove(id);
        current.blinkOff.remove(id);
        current.eyeKeys.remove(id);
        current.eyeSetups.remove(id);
    }

    /** Marca la posicion del actor en el instante t (si ya habia una clave ahi, la mueve). */
    public static void addActorKey(String id, double t, Vec3 pos) {
        if (current == null) return;
        List<PosKey> keys = current.tracks.get(id);
        if (keys == null) return;
        boolean replaced = false;
        for (int i = 0; i < keys.size(); i++) {
            if (Math.abs(keys.get(i).t() - t) < 0.05) {
                keys.set(i, new PosKey(keys.get(i).t(), pos, keys.get(i).yaw()));
                replaced = true;
                break;
            }
        }
        if (!replaced) keys.add(new PosKey(round2(t), pos, null));
        keys.sort(Comparator.comparingDouble(PosKey::t));

        boolean hasEntity = false;
        for (Actor a : actors) if (a.id.equals(id)) hasEntity = true;
        if (!hasEntity) spawnActorEntity(id);
        else seek(elapsed());
    }

    public static void deleteActorKeyNear(String id, double t) {
        if (current == null) return;
        List<PosKey> keys = current.tracks.get(id);
        if (keys == null || keys.isEmpty()) return;
        int best = -1;
        double bestDistance = 0.25;
        for (int i = 0; i < keys.size(); i++) {
            double d = Math.abs(keys.get(i).t() - t);
            if (d <= bestDistance) { bestDistance = d; best = i; }
        }
        if (best < 0) return;
        keys.remove(best);
        if (keys.isEmpty()) removeActorEntity(id);
        else seek(elapsed());
    }

    /** Gira al actor, en el instante t, para que mire hacia un punto (crea una clave ahi si no la habia). */
    public static void faceActorTowards(String id, double t, Vec3 target) {
        if (current == null) return;
        List<PosKey> keys = current.tracks.get(id);
        if (keys == null || keys.isEmpty()) return;
        int index = -1;
        for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t() - t) < 0.05) index = i;
        if (index < 0) {
            keys.add(new PosKey(round2(t), evalPos(keys, t), null));
            keys.sort(Comparator.comparingDouble(PosKey::t));
            for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t() - t) < 0.05) index = i;
        }
        PosKey k = keys.get(index);
        double yaw = Math.toDegrees(Math.atan2(-(target.x - k.pos().x), target.z - k.pos().z));
        keys.set(index, new PosKey(k.t(), k.pos(), yaw));
        seek(elapsed());
    }

    private static void applyScale(Mannequin m, String id) { applyScale(m, id, current.scales); }

    private static void applyScale(Mannequin m, String id, Map<String, Float> scales) {
        AttributeInstance attribute = m.getAttribute(Attributes.SCALE);
        if (attribute != null) attribute.setBaseValue(scales.getOrDefault(id, 1.0f));
    }

    /** Cambia la escala del actor (por ejemplo 0.5 para un bebe). */
    public static void adjustActorScale(String id, float delta) {
        if (current == null) return;
        float next = Math.max(0.2f, Math.min(3.0f, Math.round((current.scales.getOrDefault(id, 1.0f) + delta) * 100f) / 100f));
        if (Math.abs(next - 1.0f) < 0.001f) current.scales.remove(id);
        else current.scales.put(id, next);
        for (Actor a : actors) if (a.id.equals(id)) applyScale(a.entity, id);
    }

    /** Activa o desactiva la animacion stand del actor (cuando esta quieto). */
    public static void toggleActorIdle(String id) {
        if (current == null) return;
        if (!current.idleOff.remove(id)) current.idleOff.add(id);
    }

    public static void toggleActorType(String id) {
        if (current == null) return;
        ActorDef d = defOf(id);
        boolean toPlayer = !"player".equals(d.type());
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), toPlayer ? null : d.skin(), d.model(),
                toPlayer ? "player" : null, toPlayer ? Math.max(1, d.slot()) : 0));
    }

    public static void cycleActorSlot(String id) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), d.skin(), d.model(), d.type(), d.slot() % 10 + 1));
    }

    public static void cycleActorSkin(String id) {
        if (current == null) return;
        ActorDef d = defOf(id);
        List<String> options = new ArrayList<>();
        options.add(null); // null = skin por defecto
        options.addAll(availableSkins());
        String now = d.skin() == null ? null : d.skin().replace("enzoland-5-mod:npc/", "");
        int next = 0;
        for (int i = 0; i < options.size(); i++) if (Objects.equals(options.get(i), now)) next = (i + 1) % options.size();
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), options.get(next), d.model(), d.type(), d.slot()));
    }

    public static void cycleActorModel(String id) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), d.skin(), "wide".equals(d.model()) ? "slim" : "wide", d.type(), d.slot()));
    }

    public static void cycleActorHand(String id) {
        if (current == null) return;
        ActorDef d = defOf(id);
        int next = 0;
        for (int i = 0; i < HANDS.length; i++) if (Objects.equals(HANDS[i], d.mainHand())) next = (i + 1) % HANDS.length;
        setDef(id, new ActorDef(HANDS[next], d.offHand(), d.skin(), d.model(), d.type(), d.slot()));
    }

    // ------------------------------------------------------------ elecciones directas (para los selectores visuales)
    public static final int[] FX_PALETTE = {0xFFFFFF, 0xC0C0C0, 0x707070, 0x101010, 0xFF4040, 0xB02020, 0xFF9030, 0xFFC040, 0xFFE040,
            0xC0E040, 0x50E050, 0x20A040, 0x40E0C0, 0x40E0E0, 0x4090FF, 0x2040C0, 0x8050FF, 0xB050FF, 0xFF60C0, 0xFF3080,
            0x8B5A2B, 0xFFD0A0, 0x80FFFF, 0xFFFF99};

    public static List<String> actorIdsSorted() {
        List<String> ids = new ArrayList<>();
        if (current != null) ids.addAll(current.tracks.keySet());
        Collections.sort(ids);
        return ids;
    }

    public static void setActorHand(String id, String item) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(item == null || item.isEmpty() ? null : item, d.offHand(), d.skin(), d.model(), d.type(), d.slot()));
    }

    /** skinName = nombre de textures/npc (sin extension) o null para la skin por defecto. */
    public static void setActorSkin(String id, String skinName) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), skinName == null || skinName.isEmpty() ? null : skinName, d.model(), d.type(), d.slot()));
    }

    public static void setActorModel(String id, String model) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), d.skin(), model, d.type(), d.slot()));
    }

    public static void setActorSlot(String id, int slot) {
        if (current == null) return;
        ActorDef d = defOf(id);
        setDef(id, new ActorDef(d.mainHand(), d.offHand(), d.skin(), d.model(), d.type(), Math.max(1, Math.min(10, slot))));
    }

    public static int setKeyEase(int i, String ease) {
        if (current == null || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        return replaceKey(i, new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), k.cut(), ease, k.fade()));
    }

    /** {mirada, parpados} de los ojos del actor en el instante t. */
    public static String[] eyeState(String id, double t) { return eyeStateAt(id, t); }

    public static void setEyeLook(String id, double t, String look) {
        if (current == null) return;
        setEyeKey(id, t, look, eyeStateAt(id, t)[1]);
    }

    public static void setEyeLids(String id, double t, String lids) {
        if (current == null) return;
        setEyeKey(id, t, eyeStateAt(id, t)[0], lids);
    }

    /** field: kind, shape, particle, color (numero), actor o bone (vacio = ninguno). */
    public static int setFxChoice(int i, String field, String value) {
        if (current == null || i < 0 || i >= current.fx.size()) return i;
        Fx o = current.fx.get(i);
        String kind = o.kind(), shape = o.shape(), particle = o.particle(), actor = o.actor(), bone = o.bone();
        int color = o.color();
        Vec3 pos = o.pos();
        switch (field) {
            case "kind" -> kind = value;
            case "shape" -> shape = value;
            case "particle" -> particle = value;
            case "color" -> {
                try { color = Integer.parseInt(value); } catch (NumberFormatException ignored) { }
            }
            case "actor" -> {
                if (value.isEmpty()) {
                    if (o.actor() != null && pos == null) pos = fxOrigin(o);
                    actor = null;
                    bone = null;
                } else {
                    actor = value;
                    pos = null;
                }
            }
            case "bone" -> bone = value.isEmpty() ? null : value;
            default -> { }
        }
        return replaceFx(i, new Fx(o.t(), o.duration(), kind, shape, particle, color, o.radius(), o.height(), o.rate(), o.speed(),
                o.size(), actor, bone, pos, o.intensity()));
    }

    /** Puntos de muestra de una forma de efecto (x, y, z) para dibujar su icono. */
    public static List<double[]> fxShapePreview(String shape) {
        Fx fx = new Fx(0, 2, "particles", shape, "flame", 0xFFFFFF, 1f, 2f, 40f, 1f, 1f, null, null, null, 1f);
        List<double[]> points = new ArrayList<>();
        int n = 80;
        for (int i = 0; i < n; i++) {
            double[] sample = fxSample(fx, i / (double) n, i * 0.05, i, n);
            double k = shape.equals("explosion") ? 6.0 : 0.0; // la explosion se dibuja hacia donde van las particulas
            points.add(new double[]{sample[0] + sample[3] * k, sample[1] + sample[4] * k, sample[2] + sample[5] * k});
        }
        return points;
    }

    // ------------------------------------------------------------ efectos (particulas, destello, sacudida)
    public static final String[] FX_KINDS = {"particles", "flash", "shake"};
    public static final String[] FX_SHAPES = {"circulo", "aro", "espiral", "esfera", "domo", "columna", "explosion", "cono", "orbita", "nube", "estrella"};
    public static final String[] FX_PARTICLES = {"flame", "soul_fire_flame", "smoke", "large_smoke", "end_rod", "electric_spark", "crit",
            "enchanted_hit", "glow", "happy_villager", "portal", "witch", "heart", "note", "cloud", "snowflake", "firework",
            "totem_of_undying", "dragon_breath", "soul", "poof", "explosion", "lava", "dust"};
    public static final int[] FX_COLORS = {0xFFFFFF, 0xFF4040, 0xFF9030, 0xFFE040, 0x50E050, 0x40E0E0, 0x4080FF, 0xB050FF, 0xFF60C0, 0x101010};

    public record FxInfo(double t, double duration, String kind, String shape, String particle, int color, float radius, float height,
                         float rate, float speed, float size, String actor, String bone, boolean hasPos, float intensity) {}

    private static final Map<Integer, Double> fxAcc = new HashMap<>();
    private static final List<FxPlay> fxPlays = new ArrayList<>();
    private static final Map<String, ParticleOptions> FX_PARTICLE_CACHE = new HashMap<>();

    private static final class FxPlay {
        final Fx fx;
        final long startNanos = System.nanoTime();
        double acc;

        FxPlay(Fx fx) { this.fx = fx; }
    }

    public static int fxCount() { return current == null ? 0 : current.fx.size(); }

    public static FxInfo fxInfo(int i) {
        if (current == null || i < 0 || i >= current.fx.size()) return null;
        Fx f = current.fx.get(i);
        return new FxInfo(f.t(), f.duration(), f.kind(), f.shape(), f.particle(), f.color(), f.radius(), f.height(), f.rate(), f.speed(),
                f.size(), f.actor(), f.bone(), f.pos() != null, f.intensity());
    }

    private static int replaceFx(int i, Fx nf) {
        current.fx.set(i, nf);
        current.fx.sort(Comparator.comparingDouble(Fx::t));
        fxAcc.clear();
        return current.fx.indexOf(nf);
    }

    /** Agrega un efecto de particulas en el instante t, pegado a un actor o en un punto del mundo. */
    public static int addFx(double t, Vec3 pos, String actorId) {
        if (current == null) return -1;
        Fx fx = new Fx(round2(t), 2.0, "particles", "espiral", "flame", 0xFF9030, 1.0f, 2.0f, 40f, 1.0f, 1.0f,
                actorId, null, actorId == null ? pos : null, 1.0f);
        current.fx.add(fx);
        current.fx.sort(Comparator.comparingDouble(Fx::t));
        return current.fx.indexOf(fx);
    }

    public static int setFxTiming(int i, double t, double duration, boolean reseek) {
        FxInfo f = fxInfo(i);
        if (f == null) return i;
        Fx o = current.fx.get(i);
        return replaceFx(i, new Fx(round2(Math.max(0.0, t)), round2(Math.max(0.2, duration)), o.kind(), o.shape(), o.particle(), o.color(),
                o.radius(), o.height(), o.rate(), o.speed(), o.size(), o.actor(), o.bone(), o.pos(), o.intensity()));
    }

    /** field: t, duration, radius, height, rate, speed, size o intensity. */
    public static int adjustFx(int i, String field, double delta) {
        if (current == null || i < 0 || i >= current.fx.size()) return i;
        Fx o = current.fx.get(i);
        double t = o.t(), duration = o.duration();
        float radius = o.radius(), height = o.height(), rate = o.rate(), speed = o.speed(), size = o.size(), intensity = o.intensity();
        switch (field) {
            case "t" -> t = round2(Math.max(0.0, Math.min(current.duration, o.t() + delta)));
            case "d" -> duration = round2(Math.max(0.2, Math.min(60.0, o.duration() + delta)));
            case "radius" -> radius = (float) Math.max(0.1, Math.min(12.0, round2(o.radius() + delta)));
            case "height" -> height = (float) Math.max(0.0, Math.min(12.0, round2(o.height() + delta)));
            case "rate" -> rate = (float) Math.max(1.0, Math.min(400.0, round2(o.rate() + delta)));
            case "speed" -> speed = (float) Math.max(0.1, Math.min(5.0, round2(o.speed() + delta)));
            case "size" -> size = (float) Math.max(0.3, Math.min(5.0, round2(o.size() + delta)));
            case "intensity" -> intensity = (float) Math.max(0.05, Math.min(3.0, round2(o.intensity() + delta)));
            default -> { }
        }
        return replaceFx(i, new Fx(t, duration, o.kind(), o.shape(), o.particle(), o.color(), radius, height, rate, speed, size,
                o.actor(), o.bone(), o.pos(), intensity));
    }

    private static int cycleIn(String[] values, String current, int dir) {
        int index = 0;
        for (int k = 0; k < values.length; k++) if (values[k].equals(current)) index = k;
        return ((index + dir) % values.length + values.length) % values.length;
    }

    /** field: kind, shape, particle, color, actor o bone. dir = 1 o -1. */
    public static int cycleFx(int i, String field, int dir) {
        if (current == null || i < 0 || i >= current.fx.size()) return i;
        Fx o = current.fx.get(i);
        String kind = o.kind(), shape = o.shape(), particle = o.particle(), actor = o.actor(), bone = o.bone();
        int color = o.color();
        Vec3 pos = o.pos();
        switch (field) {
            case "kind" -> kind = FX_KINDS[cycleIn(FX_KINDS, o.kind(), dir)];
            case "shape" -> shape = FX_SHAPES[cycleIn(FX_SHAPES, o.shape(), dir)];
            case "particle" -> particle = FX_PARTICLES[cycleIn(FX_PARTICLES, o.particle(), dir)];
            case "color" -> {
                int index = 0;
                for (int k = 0; k < FX_COLORS.length; k++) if (FX_COLORS[k] == o.color()) index = k;
                color = FX_COLORS[((index + dir) % FX_COLORS.length + FX_COLORS.length) % FX_COLORS.length];
            }
            case "actor" -> {
                List<String> ids = new ArrayList<>(current.tracks.keySet());
                Collections.sort(ids);
                ids.add(0, "");
                int index = ids.indexOf(o.actor() == null ? "" : o.actor());
                String next = ids.get(((Math.max(0, index) + dir) % ids.size() + ids.size()) % ids.size());
                if (next.isEmpty()) { // se despega del actor: queda donde estaba
                    if (pos == null) pos = fxOrigin(o);
                    actor = null;
                    bone = null;
                } else {
                    actor = next;
                    pos = null;
                }
            }
            case "bone" -> {
                if (o.actor() == null) break;
                String[] options = new String[CinematicPlayer.POSE_BONES.length + 1];
                options[0] = "";
                System.arraycopy(POSE_BONES, 0, options, 1, POSE_BONES.length);
                String next = options[cycleIn(options, o.bone() == null ? "" : o.bone(), dir)];
                bone = next.isEmpty() ? null : next;
            }
            default -> { }
        }
        return replaceFx(i, new Fx(o.t(), o.duration(), kind, shape, particle, color, o.radius(), o.height(), o.rate(), o.speed(),
                o.size(), actor, bone, pos, o.intensity()));
    }

    /** Pone el efecto en un punto del mundo (lo despega de cualquier actor). */
    public static void setFxPosition(int i, Vec3 pos) {
        if (current == null || i < 0 || i >= current.fx.size()) return;
        Fx o = current.fx.get(i);
        replaceFx(i, new Fx(o.t(), o.duration(), o.kind(), o.shape(), o.particle(), o.color(), o.radius(), o.height(), o.rate(), o.speed(),
                o.size(), null, null, pos, o.intensity()));
    }

    public static void deleteFx(int i) {
        if (current == null || i < 0 || i >= current.fx.size()) return;
        current.fx.remove(i);
        fxAcc.clear();
    }

    /** Reproduce el efecto ahora mismo, sin importar donde este el cursor de la escena. */
    public static void previewFx(int i) {
        if (current == null || i < 0 || i >= current.fx.size()) return;
        fxPlays.add(new FxPlay(current.fx.get(i)));
    }

    private static Vec3 fxOrigin(Fx fx) {
        if (fx.actor() != null) {
            for (Actor a : actors) {
                if (!a.id.equals(fx.actor())) continue;
                if (fx.bone() != null) {
                    Vec3 p = actorBonePivot(a.id, fx.bone());
                    if (p != null) return p;
                }
                return a.entity.position();
            }
        }
        return fx.pos();
    }

    private static ParticleOptions fxParticleOptions(Fx fx) {
        if ("dust".equals(fx.particle())) return new DustParticleOptions(fx.color() & 0xFFFFFF, Math.max(0.3f, fx.size()));
        ParticleOptions cached = FX_PARTICLE_CACHE.get(fx.particle());
        if (cached != null) return cached;
        try {
            Identifier id = fx.particle().contains(":") ? Identifier.parse(fx.particle()) : Identifier.fromNamespaceAndPath("minecraft", fx.particle());
            ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.getValue(id);
            if (type instanceof SimpleParticleType simple) {
                FX_PARTICLE_CACHE.put(fx.particle(), simple);
                return simple;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static double[] unitVector(java.util.concurrent.ThreadLocalRandom r) {
        double z = r.nextDouble() * 2 - 1, phi = r.nextDouble() * Math.PI * 2, xy = Math.sqrt(1 - z * z);
        return new double[]{xy * Math.cos(phi), z, xy * Math.sin(phi)};
    }

    /** Un punto (y su velocidad) de la forma del efecto: {x, y, z, vx, vy, vz} relativos al origen. p = avance del efecto (0 a 1). */
    private static double[] fxSample(Fx fx, double p, double time, int i, int n) {
        java.util.concurrent.ThreadLocalRandom r = java.util.concurrent.ThreadLocalRandom.current();
        double R = Math.max(0.05, fx.radius()), H = Math.max(0.0, fx.height()), S = fx.speed();
        double a = r.nextDouble() * Math.PI * 2;
        double centerY = H > 0.01 ? H * 0.5 : R;
        switch (fx.shape()) {
            case "circulo":
                return new double[]{R * Math.cos(a), 0.05, R * Math.sin(a), 0, 0.01 * S, 0};
            case "aro": {
                double rr = R * Math.min(1.0, p);
                return new double[]{rr * Math.cos(a), 0.05, rr * Math.sin(a), Math.cos(a) * 0.03 * S, 0, Math.sin(a) * 0.03 * S};
            }
            case "espiral": {
                double ang = p * Math.PI * 2 * 4 + (i % 2) * Math.PI + (i / 2) * 0.25;
                return new double[]{R * Math.cos(ang), H * p, R * Math.sin(ang), 0, 0.004 * S, 0};
            }
            case "esfera": {
                double[] u = unitVector(r);
                return new double[]{u[0] * R, centerY + u[1] * R, u[2] * R, 0, 0, 0};
            }
            case "domo": {
                double[] u = unitVector(r);
                return new double[]{u[0] * R, Math.abs(u[1]) * R, u[2] * R, 0, 0, 0};
            }
            case "columna": {
                double rr = R * Math.sqrt(r.nextDouble());
                return new double[]{rr * Math.cos(a), H * r.nextDouble(), rr * Math.sin(a), 0, 0.08 * S, 0};
            }
            case "explosion": {
                double[] u = unitVector(r);
                double speed = (0.1 + 0.3 * r.nextDouble()) * S;
                return new double[]{0, centerY, 0, u[0] * speed, u[1] * speed, u[2] * speed};
            }
            case "cono": {
                double h = H * r.nextDouble();
                double rr = H > 0.01 ? R * (h / H) : R;
                return new double[]{rr * Math.cos(a), h, rr * Math.sin(a), 0, 0.02 * S, 0};
            }
            case "orbita": {
                double ang = time * 5.5 + i * Math.PI * 2 / Math.max(1, n);
                return new double[]{R * Math.cos(ang), centerY + 0.25 * Math.sin(time * 3 + i), R * Math.sin(ang), 0, 0, 0};
            }
            case "nube": {
                double[] u = unitVector(r);
                double d = Math.cbrt(r.nextDouble()) * R;
                return new double[]{u[0] * d, centerY + u[1] * d, u[2] * d, 0, 0.005 * S, 0};
            }
            case "estrella": { // estrella de 5 puntas que va girando
                int edge = r.nextInt(10);
                double f = r.nextDouble(), spin = time * 1.2;
                double a0 = spin + edge * Math.PI / 5, a1 = spin + (edge + 1) * Math.PI / 5;
                double r0 = edge % 2 == 0 ? R : R * 0.4, r1 = edge % 2 == 0 ? R * 0.4 : R;
                double x = r0 * Math.cos(a0) + (r1 * Math.cos(a1) - r0 * Math.cos(a0)) * f;
                double z = r0 * Math.sin(a0) + (r1 * Math.sin(a1) - r0 * Math.sin(a0)) * f;
                return new double[]{x, H > 0.01 ? centerY : 0.1, z, 0, 0.005 * S, 0};
            }
            default:
                return new double[]{0, 0, 0, 0, 0, 0};
        }
    }

    private static void spawnFx(Fx fx, double p, double time, int n) {
        if (n <= 0) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        ParticleOptions options = fxParticleOptions(fx);
        Vec3 origin = fxOrigin(fx);
        if (options == null || origin == null) return;
        n = Math.min(n, 80);
        for (int i = 0; i < n; i++) {
            double[] s = fxSample(fx, p, time, i, n);
            level.addParticle(options, origin.x + s[0], origin.y + s[1], origin.z + s[2], s[3], s[4], s[5]);
        }
    }

    /** Una vez por tick: genera las particulas de los efectos activos y de las pruebas. */
    private static void tickFx(double t) {
        if (Minecraft.getInstance().level == null) return;
        if (current != null && (!paused || !editing)) {
            for (int i = 0; i < current.fx.size(); i++) {
                Fx fx = current.fx.get(i);
                if (!"particles".equals(fx.kind()) || t < fx.t() || t > fx.t() + fx.duration()) continue;
                double acc = fxAcc.getOrDefault(i, 0.0) + fx.rate() * 0.05;
                int n = (int) acc;
                fxAcc.put(i, acc - n);
                spawnFx(fx, (t - fx.t()) / Math.max(0.01, fx.duration()), t, n);
            }
        }
        Iterator<FxPlay> it = fxPlays.iterator();
        while (it.hasNext()) {
            FxPlay play = it.next();
            double local = (System.nanoTime() - play.startNanos) / 1e9;
            if (local > play.fx.duration()) { it.remove(); continue; }
            if ("particles".equals(play.fx.kind())) {
                play.acc += play.fx.rate() * 0.05;
                int n = (int) play.acc;
                play.acc -= n;
                spawnFx(play.fx, local / Math.max(0.01, play.fx.duration()), local, n);
            }
        }
    }

    /** Sube rapido y baja suave, como un destello de camara. */
    private static float fxEnvelope(double p) {
        p = Math.max(0.0, Math.min(1.0, p));
        return p < 0.1 ? (float) (p / 0.1) : (float) Math.pow(1 - (p - 0.1) / 0.9, 1.5);
    }

    /** Destello de pantalla de este instante en ARGB (0 = ninguno). En el editor solo se ve al reproducir o al probar. */
    public static int flashArgb() {
        if (current == null || !active) return 0;
        float best = 0;
        int color = 0xFFFFFF;
        if (!paused || !editing) {
            double t = elapsed();
            for (Fx fx : current.fx) {
                if (!"flash".equals(fx.kind()) || t < fx.t() || t > fx.t() + fx.duration()) continue;
                float a = fx.intensity() * fxEnvelope((t - fx.t()) / Math.max(0.01, fx.duration()));
                if (a > best) { best = a; color = fx.color(); }
            }
        }
        for (FxPlay play : fxPlays) {
            if (!"flash".equals(play.fx.kind())) continue;
            double local = (System.nanoTime() - play.startNanos) / 1e9;
            float a = play.fx.intensity() * fxEnvelope(local / Math.max(0.01, play.fx.duration()));
            if (a > best) { best = a; color = play.fx.color(); }
        }
        int alpha = (int) (Math.min(1f, best) * 255);
        return alpha <= 0 ? 0 : (alpha << 24) | (color & 0xFFFFFF);
    }

    /** Sacudida extra de camara por los efectos activos. */
    public static float fxShake() {
        if (current == null || !active) return 0f;
        float total = 0;
        if (!paused || !editing) {
            double t = elapsed();
            for (Fx fx : current.fx) {
                if (!"shake".equals(fx.kind()) || t < fx.t() || t > fx.t() + fx.duration()) continue;
                total += fx.intensity() * fxEnvelope((t - fx.t()) / Math.max(0.01, fx.duration()));
            }
        }
        for (FxPlay play : fxPlays) {
            if (!"shake".equals(play.fx.kind())) continue;
            double local = (System.nanoTime() - play.startNanos) / 1e9;
            total += play.fx.intensity() * fxEnvelope(local / Math.max(0.01, play.fx.duration()));
        }
        return total;
    }

    // ------------------------------------------------------------ gizmo de huesos y claves de actor
    // Pivotes de cada hueso en el modelo del jugador (en pixeles: x = hacia la izquierda del personaje, y = hacia arriba desde los pies).
    private static double[] bonePivotPixels(String bone) {
        return switch (bone) {
            case "head" -> new double[]{0, 24};
            case "torso" -> new double[]{0, 12};
            case "right_arm" -> new double[]{-5, 22};
            case "left_arm" -> new double[]{5, 22};
            case "right_leg" -> new double[]{-2, 12};
            case "left_leg" -> new double[]{2, 12};
            default -> new double[]{0, 12};
        };
    }

    /** Posicion en el mundo del pivote de un hueso del actor (aproximada: sin contar la pose del torso), o null si el actor no existe. */
    public static Vec3 actorBonePivot(String actorId, String bone) {
        if (current == null) return null;
        for (Actor a : actors) {
            if (!a.id.equals(actorId)) continue;
            double scale = current.scales.getOrDefault(actorId, 1.0f);
            double[] px = bonePivotPixels(bone);
            double yaw = Math.toRadians(a.entity.getYRot());
            Vec3 left = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
            return a.entity.position().add(left.scale(px[0] / 16.0 * scale)).add(0, px[1] / 16.0 * scale, 0);
        }
        return null;
    }

    public static float actorYawDegrees(String actorId) {
        for (Actor a : actors) if (a.id.equals(actorId)) return a.entity.getYRot();
        return 0f;
    }

    public static float actorScale(String actorId) {
        return current == null ? 1f : current.scales.getOrDefault(actorId, 1.0f);
    }

    /** Mueve en el tiempo las claves de una fila del actor (0 posicion, 1 pose, 2 animaciones, 3 ojos). Si ya hay una clave en el destino no se mueve. */
    public static void moveActorKeys(String actorId, int row, double oldT, double newT) {
        if (current == null) return;
        newT = round2(Math.max(0.0, Math.min(current.duration, newT)));
        final double eps = 0.011;
        switch (row) {
            case 0 -> {
                List<PosKey> keys = current.tracks.get(actorId);
                if (keys == null) return;
                int idx = -1;
                for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t() - oldT) < eps) idx = i;
                if (idx < 0) return;
                for (int i = 0; i < keys.size(); i++) if (i != idx && Math.abs(keys.get(i).t() - newT) < 0.005) return;
                PosKey k = keys.get(idx);
                keys.set(idx, new PosKey(newT, k.pos(), k.yaw()));
                keys.sort(Comparator.comparingDouble(PosKey::t));
            }
            case 1 -> {
                List<BoneKey> keys = current.poses.get(actorId);
                if (keys == null) return;
                List<Integer> moving = new ArrayList<>();
                for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t() - oldT) < eps) moving.add(i);
                if (moving.isEmpty()) return;
                for (int i = 0; i < keys.size(); i++) {
                    if (moving.contains(i)) continue;
                    for (int m : moving) {
                        if (keys.get(i).bone().equals(keys.get(m).bone()) && Math.abs(keys.get(i).t() - newT) < 0.005) return;
                    }
                }
                for (int m : moving) {
                    BoneKey k = keys.get(m);
                    keys.set(m, new BoneKey(newT, k.bone(), k.rx(), k.ry(), k.rz(), k.bend()));
                }
                keys.sort(Comparator.comparingDouble(BoneKey::t));
            }
            case 2 -> {
                int idx = -1;
                for (int i = 0; i < current.events.size(); i++) {
                    Event ev = current.events.get(i);
                    if (actorId.equals(ev.actor()) && Math.abs(ev.t() - oldT) < eps) idx = i;
                }
                if (idx < 0) return;
                Event ev = current.events.get(idx);
                current.events.set(idx, new Event(newT, ev.actor(), ev.anim()));
                current.events.sort(Comparator.comparingDouble(Event::t));
            }
            case 3 -> {
                List<EyeKey> keys = current.eyeKeys.get(actorId);
                if (keys == null) return;
                int idx = -1;
                for (int i = 0; i < keys.size(); i++) if (Math.abs(keys.get(i).t() - oldT) < eps) idx = i;
                if (idx < 0) return;
                for (int i = 0; i < keys.size(); i++) if (i != idx && Math.abs(keys.get(i).t() - newT) < 0.005) return;
                EyeKey k = keys.get(idx);
                keys.set(idx, new EyeKey(newT, k.look(), k.lids()));
                keys.sort(Comparator.comparingDouble(EyeKey::t));
            }
            default -> { return; }
        }
        seek(elapsed());
    }

    /** Borra las claves de una fila del actor en el instante t (en la pose, las de todos los huesos). */
    public static void deleteActorKeysAt(String actorId, int row, double t) {
        if (current == null) return;
        switch (row) {
            case 0 -> deleteActorKeyNear(actorId, t);
            case 1 -> {
                List<BoneKey> keys = current.poses.get(actorId);
                if (keys != null) keys.removeIf(k -> Math.abs(k.t() - t) < 0.011);
            }
            case 2 -> deleteEventNear(actorId, t);
            case 3 -> deleteEyeKeyNear(actorId, t);
            default -> { }
        }
    }

    // ------------------------------------------------------------ grabar la trayectoria de la camara libre
    private static boolean recording = false;
    private static final List<double[]> recSamples = new ArrayList<>(); // t, x, y, z, yaw, pitch
    private static List<CamKey> recBackup = null;
    private static int lastRecordCount = 0;
    private static double recLastYaw = Double.NaN;

    public static boolean isRecording() { return recording; }
    public static boolean canUndoRecording() { return recBackup != null; }
    public static int lastRecordedKeys() { return lastRecordCount; }
    public static double recordingSeconds() { return recSamples.isEmpty() ? 0 : recSamples.get(recSamples.size() - 1)[0] - recSamples.get(0)[0]; }

    /** Empieza a reproducir la escena desde el cursor y a anotar cada movimiento de la camara libre. */
    public static void startRecording() {
        if (current == null) return;
        setFreeCam(true);
        recSamples.clear();
        recLastYaw = Double.NaN;
        recording = true;
        if (paused) togglePause();
    }

    private static void sampleRecording(double t) {
        double yaw = freeYaw;
        if (!Double.isNaN(recLastYaw)) yaw = recLastYaw + (((freeYaw - recLastYaw) + 180.0) % 360.0 + 360.0) % 360.0 - 180.0; // yaw continuo, sin saltos de 360
        recLastYaw = yaw;
        recSamples.add(new double[]{t, freePos.x, freePos.y, freePos.z, yaw, freePitch});
    }

    /** Termina la grabacion: simplifica el recorrido, lo convierte en claves de camara y reemplaza las que habia en ese tramo. */
    public static int stopRecording() {
        if (!recording) return 0;
        recording = false;
        lastRecordCount = 0;
        if (current == null || recSamples.size() < 2) {
            recSamples.clear();
            return 0;
        }
        double t0 = recSamples.get(0)[0], t1 = recSamples.get(recSamples.size() - 1)[0];
        List<double[]> path = simplifyPath(recSamples);
        recSamples.clear();

        recBackup = new ArrayList<>(current.camera);
        CamKey before = null;
        for (CamKey k : recBackup) if (k.t() < t0 - 1e-6) before = k;
        float shake = before != null ? before.shake() : 0f;
        Double fov = before != null ? before.fov() : null;
        current.camera.removeIf(k -> k.t() >= t0 - 1e-6 && k.t() <= t1 + 1e-6);
        for (double[] sample : path) {
            current.camera.add(new CamKey(round2(sample[0]), new Vec3(sample[1], sample[2], sample[3]),
                    (float) sample[4], (float) sample[5], fov, shake, false, "linear", 0f));
        }
        current.camera.sort(Comparator.comparingDouble(CamKey::t));
        lastRecordCount = path.size();
        return path.size();
    }

    public static void undoRecording() {
        if (current == null || recBackup == null) return;
        current.camera.clear();
        current.camera.addAll(recBackup);
        recBackup = null;
    }

    /** Se queda con las muestras que hacen falta para que el recorrido siga viéndose igual (Ramer-Douglas-Peucker con el tiempo como parametro). */
    private static List<double[]> simplifyPath(List<double[]> pts) {
        int n = pts.size();
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        java.util.Deque<int[]> stack = new java.util.ArrayDeque<>();
        stack.push(new int[]{0, n - 1});
        while (!stack.isEmpty()) {
            int[] seg = stack.pop();
            int lo = seg[0], hi = seg[1];
            if (hi - lo < 2) continue;
            double[] a = pts.get(lo), b = pts.get(hi);
            double span = Math.max(1e-9, b[0] - a[0]);
            double worst = 0;
            int worstIndex = -1;
            for (int i = lo + 1; i < hi; i++) {
                double[] p = pts.get(i);
                double u = (p[0] - a[0]) / span;
                double dx = p[1] - (a[1] + (b[1] - a[1]) * u), dy = p[2] - (a[2] + (b[2] - a[2]) * u), dz = p[3] - (a[3] + (b[3] - a[3]) * u);
                double posErr = Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.06;                    // 6 cm
                double yawErr = Math.abs(p[4] - (a[4] + (b[4] - a[4]) * u)) / 1.5;                // 1.5 grados
                double pitchErr = Math.abs(p[5] - (a[5] + (b[5] - a[5]) * u)) / 1.5;
                double err = Math.max(posErr, Math.max(yawErr, pitchErr));
                if (err > worst) { worst = err; worstIndex = i; }
            }
            if (worst > 1.0 && worstIndex > 0) {
                keep[worstIndex] = true;
                stack.push(new int[]{lo, worstIndex});
                stack.push(new int[]{worstIndex, hi});
            }
        }
        // que no queden huecos de mas de 0.6 s entre claves (la curva entre claves muy separadas podria pasarse)
        boolean changed = true;
        while (changed) {
            changed = false;
            int prev = 0;
            for (int i = 1; i < n; i++) {
                if (!keep[i]) continue;
                if (pts.get(i)[0] - pts.get(prev)[0] > 0.6 && i - prev > 1) {
                    keep[(prev + i) / 2] = true;
                    changed = true;
                    break;
                }
                prev = i;
            }
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (keep[i]) out.add(pts.get(i));
        return out;
    }

    // ------------------------------------------------------------ edicion de claves de camara
    public record KeyInfo(double t, float shake, Double fov, boolean cut, String ease, float fade) {}

    private static final String[] EASES = {"linear", "smooth", "in", "out"};

    private static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    public static int cameraKeyCount() { return current == null ? 0 : current.camera.size(); }

    public static KeyInfo cameraKeyInfo(int i) {
        if (current == null || i < 0 || i >= current.camera.size()) return null;
        CamKey k = current.camera.get(i);
        return new KeyInfo(k.t(), k.shake(), k.fov(), k.cut(), k.ease(), k.fade());
    }

    private static int replaceKey(int i, CamKey nk) {
        current.camera.set(i, nk);
        current.camera.sort(Comparator.comparingDouble(CamKey::t));
        return current.camera.indexOf(nk);
    }

    /** Agrega una clave de camara en el instante t con lo que se esta viendo (camara libre o la camara de la escena). */
    public static int addCameraKey(double t) {
        if (current == null) return -1;
        Cam view = freeCam ? new Cam(freePos, freeYaw, freePitch, null, 0f, 0f) : evalCameraSafe();

        CamKey prev = null; // la clave anterior le pasa sus ajustes (shake, FOV, suavizado)
        for (CamKey k : current.camera) if (k.t() <= t) prev = k;
        float shake = prev != null ? prev.shake() : 0f;
        Double fov = prev != null ? prev.fov() : null;
        String ease = prev != null ? prev.ease() : "smooth";
        CamKey nk = new CamKey(round2(t), view.pos(), view.yaw(), view.pitch(), fov, shake, false, ease, 0f);

        for (int i = 0; i < current.camera.size(); i++) {
            if (Math.abs(current.camera.get(i).t() - t) < 0.05) return replaceKey(i, nk); // ya habia una ahi: se reemplaza
        }
        current.camera.add(nk);
        current.camera.sort(Comparator.comparingDouble(CamKey::t));
        return current.camera.indexOf(nk);
    }

    /** field: "t", "shake", "fov" o "fade". Devuelve el indice nuevo de la clave (puede cambiar al reordenarse). */
    public static int adjustKey(int i, String field, double delta) {
        if (current == null || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        CamKey nk = switch (field) {
            case "t" -> new CamKey(round2(Math.max(0.0, Math.min(current.duration, k.t() + delta))),
                    k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), k.cut(), k.ease(), k.fade());
            case "shake" -> new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), k.fov(),
                    (float) Math.max(0.0, round2(k.shake() + delta)), k.cut(), k.ease(), k.fade());
            case "fov" -> {
                double base = k.fov() == null ? 70.0 : k.fov();
                yield new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), Math.max(10.0, Math.min(110.0, base + delta)),
                        k.shake(), k.cut(), k.ease(), k.fade());
            }
            case "fade" -> new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), k.cut(), k.ease(),
                    (float) Math.max(0.0, Math.min(1.0, round2(k.fade() + delta))));
            default -> k;
        };
        return replaceKey(i, nk);
    }

    public static int toggleKeyCut(int i) {
        if (current == null || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        return replaceKey(i, new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), !k.cut(), k.ease(), k.fade()));
    }

    public static int cycleKeyEase(int i) {
        if (current == null || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        int next = 0;
        for (int n = 0; n < EASES.length; n++) if (EASES[n].equals(k.ease())) next = (n + 1) % EASES.length;
        return replaceKey(i, new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), k.fov(), k.shake(), k.cut(), EASES[next], k.fade()));
    }

    public static int setKeyFovAuto(int i) {
        if (current == null || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        return replaceKey(i, new CamKey(k.t(), k.pos(), k.yaw(), k.pitch(), null, k.shake(), k.cut(), k.ease(), k.fade()));
    }

    /** Copia a la clave la posicion y rotacion de la camara libre (solo tiene efecto en la vista de camara libre). */
    public static int setKeyPoseFromView(int i) {
        if (current == null || !freeCam || i < 0 || i >= current.camera.size()) return i;
        CamKey k = current.camera.get(i);
        return replaceKey(i, new CamKey(k.t(), freePos, freeYaw, freePitch, k.fov(), k.shake(), k.cut(), k.ease(), k.fade()));
    }

    public static void deleteCameraKey(int i) {
        if (current != null && i >= 0 && i < current.camera.size()) current.camera.remove(i);
    }

    public static void adjustDuration(double delta) {
        if (current != null) current.duration = Math.max(1.0, round2(current.duration + delta));
    }

    public static boolean barsEnabled() { return current != null && current.bars; }

    public static void toggleBars() { if (current != null) current.bars = !current.bars; }

    public static String currentId() { return current == null ? "" : current.id; }

    // ------------------------------------------------------------ guardado
    private static Vec3 toLocal(Vec3 world, Anchor a) {
        if (a == null) return world;
        Vec3 d = world.subtract(a.origin);
        return new Vec3(d.dot(a.right), d.y, d.dot(a.forward));
    }

    private static double yawToLocal(double yaw, Anchor a) { return a == null ? yaw : yaw - a.baseYaw; }

    private static JsonArray arr(double... values) {
        JsonArray a = new JsonArray();
        for (double v : values) a.add(round2(v));
        return a;
    }

    private static String serialize(Cinematic c) {
        JsonObject root = new JsonObject();
        root.addProperty("duration", round2(c.duration));
        if (!"world".equals(c.anchorKind)) root.addProperty("anchor", c.anchorKind);
        if ("origin".equals(c.anchorKind) && c.anchor != null) {
            root.add("origin", arr(c.anchor.origin.x, c.anchor.origin.y, c.anchor.origin.z));
            root.addProperty("origin_yaw", round2(c.anchor.baseYaw));
        }
        root.addProperty("bars", c.bars);

        JsonObject actorsObj = new JsonObject();
        for (Map.Entry<String, ActorDef> e : c.defs.entrySet()) {
            ActorDef d = e.getValue();
            JsonObject o = new JsonObject();
            if (d.type() != null) o.addProperty("type", d.type());
            if ("player".equals(d.type())) o.addProperty("slot", d.slot());
            if (d.skin() != null) o.addProperty("skin", d.skin());
            if (d.model() != null) o.addProperty("model", d.model());
            if (d.mainHand() != null) o.addProperty("main_hand", d.mainHand());
            if (d.offHand() != null) o.addProperty("off_hand", d.offHand());
            if (c.idleOff.contains(e.getKey())) o.addProperty("idle", false);
            if (c.scales.containsKey(e.getKey())) o.addProperty("scale", c.scales.get(e.getKey()));
            if (c.eyesOn.contains(e.getKey())) o.addProperty("eyes", true);
            if (c.blinkOff.contains(e.getKey())) o.addProperty("blink", false);
            EyeSetup eyeSetup = c.eyeSetups.get(e.getKey());
            if (eyeSetup != null) {
                o.add("eye_area", pointsToJson(eyeSetup.area));
                o.add("eye_pupil", pointsToJson(eyeSetup.pupil));
                if (eyeSetup.lid >= 0) o.addProperty("eye_lid", eyeSetup.lid);
                o.addProperty("eye_pupil_scale", round2(eyeSetup.pupilScale));
            }
            actorsObj.add(e.getKey(), o);
        }
        Set<String> extras = new HashSet<>(c.idleOff);
        extras.addAll(c.scales.keySet());
        extras.addAll(c.eyesOn);
        extras.addAll(c.blinkOff);
        for (String id : extras) {
            if (c.defs.containsKey(id)) continue;
            JsonObject o = new JsonObject();
            if (c.idleOff.contains(id)) o.addProperty("idle", false);
            if (c.scales.containsKey(id)) o.addProperty("scale", c.scales.get(id));
            if (c.eyesOn.contains(id)) o.addProperty("eyes", true);
            if (c.blinkOff.contains(id)) o.addProperty("blink", false);
            actorsObj.add(id, o);
        }
        root.add("actors", actorsObj);

        JsonObject tracksObj = new JsonObject();
        for (Map.Entry<String, List<PosKey>> e : c.tracks.entrySet()) {
            JsonArray keys = new JsonArray();
            for (PosKey k : e.getValue()) {
                JsonObject o = new JsonObject();
                o.addProperty("t", round2(k.t()));
                Vec3 p = toLocal(k.pos(), c.anchor);
                o.add("pos", arr(p.x, p.y, p.z));
                if (k.yaw() != null) o.addProperty("yaw", round2(yawToLocal(k.yaw(), c.anchor)));
                keys.add(o);
            }
            tracksObj.add(e.getKey(), keys);
        }
        root.add("tracks", tracksObj);

        JsonArray cam = new JsonArray();
        for (CamKey k : c.camera) {
            JsonObject o = new JsonObject();
            o.addProperty("t", round2(k.t()));
            Vec3 p = toLocal(k.pos(), c.anchor);
            o.add("pos", arr(p.x, p.y, p.z));
            o.add("rot", arr(yawToLocal(k.yaw(), c.anchor), k.pitch()));
            if (k.fov() != null) o.addProperty("fov", round2(k.fov()));
            o.addProperty("shake", round2(k.shake()));
            if (k.cut()) o.addProperty("cut", true);
            o.addProperty("ease", k.ease());
            if (k.fade() != 0f) o.addProperty("fade", round2(k.fade()));
            cam.add(o);
        }
        root.add("camera", cam);

        JsonArray subs = new JsonArray();
        for (Subtitle sub : c.subtitles) {
            JsonObject o = new JsonObject();
            o.addProperty("t", round2(sub.t()));
            o.addProperty("speaker", sub.speaker());
            o.addProperty("text", sub.text());
            o.addProperty("duration", round2(sub.duration()));
            subs.add(o);
        }
        root.add("subtitles", subs);

        JsonArray audioArr = new JsonArray();
        for (AudioCue cue : c.audio) {
            JsonObject o = new JsonObject();
            o.addProperty("t", round2(cue.t()));
            o.addProperty("sound", cue.sound());
            o.addProperty("volume", round2(cue.volume()));
            if (cue.fadeIn() > 0) o.addProperty("fade_in", round2(cue.fadeIn()));
            if (cue.fadeOut() > 0) o.addProperty("fade_out", round2(cue.fadeOut()));
            if (cue.length() > 0) o.addProperty("length", round2(cue.length()));
            if (cue.reverb() > 0) o.addProperty("reverb", round2(cue.reverb()));
            if (cue.offset() > 0) o.addProperty("offset", round2(cue.offset()));
            audioArr.add(o);
        }
        root.add("audio", audioArr);

        JsonArray fxArr = new JsonArray();
        for (Fx fx : c.fx) {
            JsonObject o = new JsonObject();
            o.addProperty("t", round2(fx.t()));
            o.addProperty("duration", round2(fx.duration()));
            o.addProperty("kind", fx.kind());
            if ("particles".equals(fx.kind())) {
                o.addProperty("shape", fx.shape());
                o.addProperty("particle", fx.particle());
                o.addProperty("radius", round2(fx.radius()));
                o.addProperty("height", round2(fx.height()));
                o.addProperty("rate", round2(fx.rate()));
                o.addProperty("speed", round2(fx.speed()));
                o.addProperty("size", round2(fx.size()));
                if (fx.actor() != null) o.addProperty("actor", fx.actor());
                if (fx.bone() != null) o.addProperty("bone", fx.bone());
            } else {
                o.addProperty("intensity", round2(fx.intensity()));
            }
            o.addProperty("color", fx.color());
            if (fx.pos() != null && fx.actor() == null) {
                Vec3 p = toLocal(fx.pos(), c.anchor);
                o.add("pos", arr(p.x, p.y, p.z));
            }
            fxArr.add(o);
        }
        if (fxArr.size() > 0) root.add("effects", fxArr);

        JsonObject eyeObj = new JsonObject();
        for (Map.Entry<String, List<EyeKey>> e : c.eyeKeys.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            JsonArray list = new JsonArray();
            for (EyeKey k : e.getValue()) {
                JsonObject o = new JsonObject();
                o.addProperty("t", round2(k.t()));
                o.addProperty("look", k.look());
                o.addProperty("lids", k.lids());
                list.add(o);
            }
            eyeObj.add(e.getKey(), list);
        }
        root.add("eye_keys", eyeObj);

        JsonArray evs = new JsonArray();
        for (Event ev : c.events) {
            JsonObject o = new JsonObject();
            o.addProperty("t", round2(ev.t()));
            if (ev.actor() != null) o.addProperty("actor", ev.actor());
            if (ev.anim() != null) o.addProperty("anim", ev.anim());
            evs.add(o);
        }
        root.add("events", evs);

        JsonObject posesObj = new JsonObject();
        for (Map.Entry<String, List<BoneKey>> e : c.poses.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            JsonArray list = new JsonArray();
            for (BoneKey k : e.getValue()) {
                JsonObject o = new JsonObject();
                o.addProperty("t", round2(k.t()));
                o.addProperty("bone", k.bone());
                o.add("rot", arr(k.rx(), k.ry(), k.rz()));
                if (k.bend() != 0f) o.addProperty("bend", round2(k.bend()));
                list.add(o);
            }
            posesObj.add(e.getKey(), list);
        }
        root.add("poses", posesObj);

        return new GsonBuilder().setPrettyPrinting().create().toJson(root);
    }

    /** Guarda la cinematica abierta en <carpeta del juego>/enzoland5/cinematics/<id>.json. Devuelve null si salio bien, o el error. */
    public static String save() {
        if (current == null) return "no hay cinematica abierta";
        try {
            Files.createDirectories(folder());
            Files.writeString(folder().resolve(current.id + ".json"), serialize(current));
            return null;
        } catch (Exception e) {
            return e.toString();
        }
    }

    /** Crea una cinematica vacia en el lugar donde estas parado (mirando hacia donde miras) y abre el editor. */
    public static void createNew(String id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Path file = folder().resolve(id + ".json");
        if (Files.exists(file)) {
            say("Ya existe '" + id + "'. Usa /cine edit " + id);
            return;
        }
        Vec3 p = mc.player.position();
        float yaw = Math.round(Enzoland5CameraState.getCameraYaw() / 15.0) * 15f; // redondeado a 15 grados
        String json = String.format(Locale.ROOT, """
                {
                  "duration": 10.0,
                  "anchor": "origin",
                  "origin": [%.2f, %.2f, %.2f],
                  "origin_yaw": %.1f,
                  "bars": false,
                  "actors": {},
                  "tracks": {},
                  "camera": [
                    { "t": 0.0, "pos": [0, 1.6, 0], "rot": [0, 5], "shake": 0, "ease": "smooth" }
                  ],
                  "subtitles": [],
                  "events": []
                }
                """, p.x, p.y, p.z, yaw);
        try {
            Files.createDirectories(folder());
            Files.writeString(file, json);
        } catch (IOException e) {
            say("No se pudo crear: " + e.getMessage());
            return;
        }
        startEditor(id);
    }

    // --- datos para CinematicScreen (barras, fundido) ---
    public static double timeSeconds() { return elapsed(); }
    public static double duration() { return current != null ? current.duration : 0; }
    public static boolean showBars() { return current == null || current.bars; }
    public static float cameraFade() {
        if (!active || current == null) return 0f;
        return evalCameraSafe().fade();
    }

    public static Vec3 cameraPosition() { return freeCam ? freePos : evalCameraSafe().pos(); }

    public static float cameraYaw() {
        if (freeCam) return freeYaw;
        Cam c = evalCameraSafe();
        return c.yaw() + (float) (Enzoland5CameraState.getShakeYawOffset() * (c.shake() + fxShake()));
    }

    public static float cameraPitch() {
        if (freeCam) return freePitch;
        Cam c = evalCameraSafe();
        return c.pitch() + (float) (Enzoland5CameraState.getShakePitchOffset() * (c.shake() + fxShake()));
    }

    /** FOV del plano actual, o null si el plano no define uno (todavia no se aplica: falta el mixin de FOV). */
    public static Double cameraFov() { return freeCam ? null : evalCameraSafe().fov(); }
}