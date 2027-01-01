package com.jesz.createdieselgenerators.content.diesel_engine.huge;

import com.simibubi.create.content.kinetics.base.GeneratingKineticBlockEntity;
import net.createmod.catnip.data.Couple;
import net.createmod.catnip.data.Pair;
import net.createmod.catnip.nbt.NBTHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static com.jesz.createdieselgenerators.content.diesel_engine.huge.HugeDieselEngineBlock.FACING;
import static com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock.AXIS;

public class PoweredEngineShaftBlockEntity extends GeneratingKineticBlockEntity {
    float stressCapacity;
    float speed;
    int movementDirection;
    BlockPos lastKnownPos = worldPosition;

    public PoweredEngineShaftBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        movementDirection = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (!worldPosition.equals(lastKnownPos)) {
            BlockPos offset = worldPosition.subtract(lastKnownPos);
            lastKnownPos = worldPosition;

            for (int i = 0; i < engines.size(); i++) {
                Pair<BlockPos, Couple<Float>> engine = engines.get(i);
                if (engine != null)
                    engines.set(i, Pair.of(engine.getFirst().offset(offset), engine.getSecond()));
            }
        }
    }

    public boolean isEngineForConnectorDisplay(BlockPos pos ) {

        Direction.Axis axis = getBlockState().getValue(AXIS);
        for (Direction d : List.of(axis == Direction.Axis.Z ? Direction.UP : Direction.NORTH, axis == Direction.Axis.Z ? Direction.DOWN : Direction.SOUTH, axis == Direction.Axis.X ? Direction.UP : Direction.EAST, axis == Direction.Axis.X ? Direction.DOWN : Direction.WEST)) {
            BlockState st = getLevel().getBlockState(getBlockPos().relative(d, 2));
            if(st.getBlock() instanceof HugeDieselEngineBlock && st.getValue(FACING) == d.getOpposite())
                return(getBlockPos().relative(d, 2).equals(pos));
        }
        return false;
    }

    public List<Pair<BlockPos, Couple<Float>>> engines = new ArrayList<>(4);

    public void update(BlockPos sourcePos, int direction, float stress, float speed) {
        Pair<BlockPos, Couple<Float>> found = null;
        for (Pair<BlockPos, Couple<Float>> engine : engines)
            if (engine.getFirst().equals(sourcePos)) {
                found = engine;
                break;
            }

        List<Pair<BlockPos, Couple<Float>>> newEngines = new ArrayList<>(engines);
        if (found != null) {
            Couple<Float> status = found.getSecond();
            if (status.getFirst() == stress && status.getSecond() == speed)
                return;
            newEngines.remove(found);
        }
        newEngines.add(Pair.of(sourcePos, Couple.create(stress, speed)));
        engines = newEngines;


        AtomicReference<Float> maxSpeed = new AtomicReference<>(0f);

        for (Pair<BlockPos, Couple<Float>> engine : engines) {
            if (engine.getSecond().getSecond() > maxSpeed.get())
                maxSpeed.set(engine.getSecond().getSecond());
        }

        this.speed = maxSpeed.get();
        this.movementDirection = direction;

        reActivateSource = true;
    }

    public void removeGenerator(BlockPos sourcePos) {
        List<Pair<BlockPos, Couple<Float>>> newEngines = new ArrayList<>(engines);
        boolean removed = newEngines.removeIf(p -> p.getFirst().equals(sourcePos));
        engines = newEngines;

        if (engines.isEmpty()) {
            movementDirection = 0;
            speed = 0;
            stressCapacity = 0;
        } else if (removed) {
            float maxSpeed = 0f;
            for (Pair<BlockPos, Couple<Float>> engine : engines) {
                if (engine.getSecond().getSecond() > maxSpeed)
                    maxSpeed = engine.getSecond().getSecond();
            }
            this.speed = maxSpeed;
        }
        if (removed)
            reActivateSource = true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);

        tag.putInt("Direction", movementDirection);
        ListTag engineList = new ListTag();

        for (Pair<BlockPos, Couple<Float>> engine : List.copyOf(engines)) {
            CompoundTag engineTag = new CompoundTag();
            engineTag.putFloat("Capacity", engine.getSecond().getFirst());
            engineTag.putFloat("Speed", engine.getSecond().getSecond());
            engineTag.put("Pos", NbtUtils.writeBlockPos(engine.getFirst()));
            engineList.add(engineTag);
        };
        tag.putFloat("GeneratedSpeed", speed);
        tag.put("Engines", engineList);
        tag.put("LastKnownPos", NbtUtils.writeBlockPos(lastKnownPos));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        movementDirection = tag.getInt("Direction");

        ListTag engineList = tag.getList("Engines", CompoundTag.TAG_COMPOUND);
        List<Pair<BlockPos, Couple<Float>>> newEngines = new ArrayList<>();
        for (int i = 0; i < engineList.size(); i++) {
            newEngines.add(Pair.of(NBTHelper.readBlockPos(engineList.getCompound(i), "Pos"),
                    Couple.create(engineList.getCompound(i).getFloat("Capacity"),
                            engineList.getCompound(i).getFloat("Speed"))));
        }
        engines = newEngines;

        speed = tag.getFloat("GeneratedSpeed");
        lastKnownPos = NBTHelper.readBlockPos(tag, "LastKnownPos");
    }

    @Override
    public float getGeneratedSpeed() {
        return movementDirection * speed;
    }

    @Override
    public float calculateAddedStressCapacity() {
        if (movementDirection == 0 || speed <= 0) {
            this.lastCapacityProvided = 0;
            return 0;
        }
        float totalCapacity = 0;
        for (Pair<BlockPos, Couple<Float>> engine : engines)
            totalCapacity += engine.getSecond().getFirst() * engine.getSecond().getSecond();
        float capacity = totalCapacity / speed;
        this.lastCapacityProvided = capacity;
        return capacity;
    }

    @Override
    public int getRotationAngleOffset(Direction.Axis axis) {
        int combinedCoords = axis.choose(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
        return super.getRotationAngleOffset(axis) + (combinedCoords % 2 == 0 ? 180 : 0);
    }
}
