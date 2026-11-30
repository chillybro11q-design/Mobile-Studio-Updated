package com.goydevv.studrblx.engine;

import com.goydevv.studrblx.model.CFrame;
import com.goydevv.studrblx.model.EnumValue;
import com.goydevv.studrblx.model.Instance;
import com.goydevv.studrblx.model.InstanceFactory;
import com.goydevv.studrblx.model.Vector3;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Editable animation used by the Animation Editor. Joint names are PART names
 * (e.g. "Torso", "Left Arm"), because that is what AnimPlayer.transform() looks up.
 * Rotations are stored in degrees (XYZ, same order as CFrame.Angles).
 */
public final class AnimEditorModel {
    public static final class Key {
        public float t;
        public float rx, ry, rz;
        public float px, py, pz;
        public int style;   // 0 Linear,1 Constant,2 Elastic,3 Cubic,4 Bounce
        public int dir;     // 0 In,1 Out,2 InOut

        public Key(float t) { this.t = t; }

        public Key copy() {
            Key k = new Key(t);
            k.rx = rx; k.ry = ry; k.rz = rz; k.px = px; k.py = py; k.pz = pz;
            k.style = style; k.dir = dir;
            return k;
        }

        public CFrame toCFrame() {
            float d = (float) (Math.PI / 180.0);
            CFrame r = CFrame.INSTANCE.angles(rx * d, ry * d, rz * d);
            return r.withPosition(new Vector3(px, py, pz));
        }

        public static Key fromCFrame(float t, CFrame cf, int style, int dir) {
            Key k = new Key(t);
            Vector3 e = cf.toEulerXYZ();
            float d = (float) (180.0 / Math.PI);
            k.rx = e.getX() * d; k.ry = e.getY() * d; k.rz = e.getZ() * d;
            Vector3 p = cf.getPosition();
            k.px = p.getX(); k.py = p.getY(); k.pz = p.getZ();
            k.style = style; k.dir = dir;
            return k;
        }
    }

    public static final String[] R6_PARTS = {"HumanoidRootPart", "Torso", "Head", "Left Arm", "Right Arm", "Left Leg", "Right Leg"};
    public static final String[] R15_PARTS = {"HumanoidRootPart", "LowerTorso", "UpperTorso", "Head",
            "LeftUpperArm", "LeftLowerArm", "LeftHand", "RightUpperArm", "RightLowerArm", "RightHand",
            "LeftUpperLeg", "LeftLowerLeg", "LeftFoot", "RightUpperLeg", "RightLowerLeg", "RightFoot"};
    public static final String[] STYLES = {"Linear", "Constant", "Elastic", "Cubic", "Bounce"};
    public static final String[] DIRS = {"In", "Out", "InOut"};

    public String name = "NewAnimation";
    public float length = 1.0f;
    public boolean looped = true;
    public int priority = 2; // Action
    public final LinkedHashMap<String, ArrayList<Key>> tracks = new LinkedHashMap<>();

    public static AnimEditorModel newRig(boolean r15) {
        AnimEditorModel m = new AnimEditorModel();
        for (String p : (r15 ? R15_PARTS : R6_PARTS)) {
            m.tracks.put(p, new ArrayList<Key>());
        }
        return m;
    }

    private static final Comparator<Key> BY_TIME = new Comparator<Key>() {
        @Override public int compare(Key a, Key b) { return Float.compare(a.t, b.t); }
    };

    public ArrayList<Key> track(String joint) {
        ArrayList<Key> l = tracks.get(joint);
        if (l == null) { l = new ArrayList<>(); tracks.put(joint, l); }
        return l;
    }

    /** Key within eps seconds of t, or null. */
    public Key keyAt(String joint, float t, float eps) {
        ArrayList<Key> l = tracks.get(joint);
        if (l == null) return null;
        for (Key k : l) if (Math.abs(k.t - t) <= eps) return k;
        return null;
    }

    /** Sets (or creates) a key at time t. Returns it. */
    public Key setKey(String joint, float t, float rx, float ry, float rz) {
        t = Math.max(0f, Math.min(length, t));
        Key k = keyAt(joint, t, 0.001f);
        if (k == null) {
            k = new Key(t);
            // inherit easing from the previous key so curves stay consistent
            Key prev = sampleKeyBefore(joint, t);
            if (prev != null) { k.style = prev.style; k.dir = prev.dir; }
            track(joint).add(k);
            Collections.sort(track(joint), BY_TIME);
        }
        k.rx = rx; k.ry = ry; k.rz = rz;
        return k;
    }

    private Key sampleKeyBefore(String joint, float t) {
        Key best = null;
        ArrayList<Key> l = tracks.get(joint);
        if (l == null) return null;
        for (Key k : l) if (k.t < t && (best == null || k.t > best.t)) best = k;
        return best;
    }

    public void removeKey(String joint, Key k) {
        ArrayList<Key> l = tracks.get(joint);
        if (l != null) l.remove(k);
    }

    public void moveKey(String joint, Key k, float newT) {
        k.t = Math.max(0f, Math.min(length, newT));
        ArrayList<Key> l = tracks.get(joint);
        if (l != null) Collections.sort(l, BY_TIME);
    }

    public void setLength(float newLen) {
        length = Math.max(0.1f, newLen);
        for (ArrayList<Key> l : tracks.values()) {
            for (Key k : l) if (k.t > length) k.t = length;
        }
    }

    /** Pose of a joint at time t in degrees {rx,ry,rz}; zeros if the joint has no keys. */
    public float[] sampleEuler(String joint, float t) {
        ArrayList<Key> l = tracks.get(joint);
        if (l == null || l.isEmpty()) return new float[]{0f, 0f, 0f};
        if (l.size() == 1 || t <= l.get(0).t) { Key k = l.get(0); return new float[]{k.rx, k.ry, k.rz}; }
        Key last = l.get(l.size() - 1);
        if (t >= last.t) return new float[]{last.rx, last.ry, last.rz};
        int i = 0;
        while (i < l.size() - 2 && l.get(i + 1).t <= t) i++;
        Key a = l.get(i), b = l.get(i + 1);
        float span = b.t - a.t;
        float u = span <= 1e-5f ? 1f : AnimClip.INSTANCE.ease((t - a.t) / span, a.style, a.dir);
        return new float[]{a.rx + (b.rx - a.rx) * u, a.ry + (b.ry - a.ry) * u, a.rz + (b.rz - a.rz) * u};
    }

    public boolean isEmpty() {
        for (ArrayList<Key> l : tracks.values()) if (!l.isEmpty()) return false;
        return true;
    }

    /** Runtime clip for previewing with AnimPlayer. Null when there are no keys. */
    public AnimClip toClip() {
        LinkedHashMap<String, AnimClip.Key[]> map = new LinkedHashMap<>();
        for (Map.Entry<String, ArrayList<Key>> e : tracks.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            ArrayList<Key> sorted = new ArrayList<>(e.getValue());
            Collections.sort(sorted, BY_TIME);
            AnimClip.Key[] arr = new AnimClip.Key[sorted.size()];
            for (int i = 0; i < arr.length; i++) {
                Key k = sorted.get(i);
                arr[i] = new AnimClip.Key(k.t, k.toCFrame(), k.style, k.dir);
            }
            map.put(e.getKey(), arr);
        }
        if (map.isEmpty()) return null;
        return new AnimClip(length, looped, priority, map);
    }

    /** Builds a KeyframeSequence > Keyframe > Pose tree (flat poses; AnimClip.from reads these). */
    public Instance toKeyframeSequence() {
        Instance seq = InstanceFactory.INSTANCE.create("KeyframeSequence");
        seq.setName(name);
        seq.set("Loop", Boolean.valueOf(looped), false);
        seq.set("Priority", new EnumValue(priority), false);
        // Collect distinct key times across all joints
        ArrayList<Float> times = new ArrayList<>();
        for (ArrayList<Key> l : tracks.values()) {
            for (Key k : l) {
                boolean found = false;
                for (Float f : times) if (Math.abs(f - k.t) < 0.0005f) { found = true; break; }
                if (!found) times.add(k.t);
            }
        }
        Collections.sort(times);
        for (Float t : times) {
            Instance kf = new Instance("Keyframe");
            kf.set("Name", "Keyframe", false);
            kf.set("Time", Float.valueOf(t), false);
            for (Map.Entry<String, ArrayList<Key>> e : tracks.entrySet()) {
                for (Key k : e.getValue()) {
                    if (Math.abs(k.t - t) < 0.0005f) {
                        Instance pose = new Instance("Pose");
                        pose.set("Name", e.getKey(), false);
                        pose.set("CFrame", k.toCFrame(), false);
                        pose.set("EasingStyle", new EnumValue(k.style), false);
                        pose.set("EasingDirection", new EnumValue(k.dir), false);
                        pose.set("Weight", Float.valueOf(1.0f), false);
                        pose.setParent(kf, -1);
                    }
                }
            }
            kf.setParent(seq, -1);
        }
        return seq;
    }

    /** Loads a KeyframeSequence instance into a new editable model. Null if invalid. */
    public static AnimEditorModel fromSequence(Instance seq) {
        AnimClip clip = AnimClip.INSTANCE.from(seq);
        if (clip == null) return null;
        AnimEditorModel m = new AnimEditorModel();
        m.name = seq.getName();
        m.length = Math.max(0.1f, clip.getLength());
        m.looped = clip.getLooped();
        m.priority = clip.getPriority();
        for (String joint : clip.getJointNames()) {
            AnimClip.Key[] keys = clip.getKeys(joint);
            if (keys == null) continue;
            ArrayList<Key> l = new ArrayList<>();
            for (AnimClip.Key k : keys) l.add(Key.fromCFrame(k.getT(), k.getCf(), k.getStyle(), k.getDir()));
            m.tracks.put(joint, l);
        }
        return m;
    }
}
