package com.massrelics.mirror;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;

/** What the reflection is doing. Only the order is saved: what's left to do is read from the world, so it goes on after you come back. */
public record Job(int type, String dim, BlockPos a, BlockPos b, String item, int slot, int turns, int done, int total, String needs) {
    public static final int NONE = 0, FLATTEN = 1, CLEAR = 2, FILL = 3, BUILD = 4;
    public static final Job NO_JOB = new Job(NONE, "", BlockPos.ZERO, BlockPos.ZERO, "", 0, 0, 0, 0, "");

    public static final MapCodec<Job> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(Codec.INT.fieldOf("type").forGetter(Job::type), Codec.STRING.fieldOf("dim").forGetter(Job::dim),
            BlockPos.CODEC.fieldOf("a").forGetter(Job::a), BlockPos.CODEC.fieldOf("b").forGetter(Job::b), Codec.STRING.fieldOf("item").forGetter(Job::item),
            Codec.INT.fieldOf("slot").forGetter(Job::slot), Codec.INT.fieldOf("turns").forGetter(Job::turns), Codec.INT.fieldOf("done").forGetter(Job::done),
            Codec.INT.fieldOf("total").forGetter(Job::total), Codec.STRING.fieldOf("needs").forGetter(Job::needs)).apply(i, Job::new));

    public boolean active() { return type != NONE; }
    Job progress(int done, int total, String needs) { return new Job(type, dim, a, b, item, slot, turns, done, total, needs); }
}
