package com.joyg63tk.jginfest.entity.ai;

import com.joyg63tk.jginfest.block.HiveDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Pathfinding for hive members: closed hive doors count as open space (members walk through them), so
 * routes through the hive don't stop at a sealed doorway.
 */
public class HiveWalkNodeEvaluator extends WalkNodeEvaluator {
    @Override
    public PathType getPathType(PathfindingContext context, int x, int y, int z) {
        if (context.level().getBlockState(new BlockPos(x, y, z)).getBlock() instanceof HiveDoorBlock) return PathType.OPEN;
        return super.getPathType(context, x, y, z);
    }
}
