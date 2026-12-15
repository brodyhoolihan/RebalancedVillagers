package dev.villagertrades.mixin;

import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.UUID;

@Mixin(ZombieVillager.class)
public interface ZombieVillagerAccessor {
    /** UUID of the player who started the cure (feeding the golden apple). */
    @Accessor("conversionStarter")
    UUID villagertrades$getConversionStarter();
}
