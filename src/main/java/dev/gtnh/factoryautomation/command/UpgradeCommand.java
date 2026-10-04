package dev.gtnh.factoryautomation.command;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

import dev.gtnh.factoryautomation.upgrade.DetectionResult;
import dev.gtnh.factoryautomation.upgrade.GregTechUpgradeDetector;
import dev.gtnh.factoryautomation.upgrade.UpgradeEntry;

/** Server-side, read-only inspection, available to all players. */
public final class UpgradeCommand extends CommandBase {

    private static final int MAX_DISPLAYED_CANDIDATES = 8;
    private final GregTechUpgradeDetector detector;

    public UpgradeCommand(GregTechUpgradeDetector detector) {
        this.detector = detector;
    }

    @Override
    public String getCommandName() {
        return "factoryupgrade";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "factoryautomation.command.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 1 && "status".equals(args[0])) {
            send(sender, "index", detector.variantCount(), detector.familyCount(), detector.alternativeGlassCount());
            return;
        }
        if (args.length == 1 && "held".equals(args[0])) {
            report(sender, detector.detect(getCommandSenderAsPlayer(sender).getHeldItem()));
            return;
        }
        if (args.length == 4 && "inspect".equals(args[0])) {
            int x = parseInt(sender, args[1]);
            int y = parseInt(sender, args[2]);
            int z = parseInt(sender, args[3]);
            report(sender, detector.detect(sender.getEntityWorld(), x, y, z));
            return;
        }
        if (args.length == 0 || (args.length == 1 && "inspect".equals(args[0]))) {
            EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            // Use the same reach as normal block interaction, computed on the server.
            double reach = player.theItemInWorldManager.getBlockReachDistance();
            Vec3 start = Vec3.createVectorHelper(player.posX, player.posY + player.getEyeHeight(), player.posZ);
            Vec3 look = player.getLook(1.0F);
            MovingObjectPosition hit = player.worldObj
                .rayTraceBlocks(start, start.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach));
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                send(sender, "no_block");
            } else {
                report(sender, detector.detect(player.worldObj, hit.blockX, hit.blockY, hit.blockZ));
            }
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }

    private void report(ICommandSender sender, DetectionResult result) {
        send(
            sender,
            "status." + result.getStatus()
                .name()
                .toLowerCase(java.util.Locale.ROOT));
        if (result.getSource() != null) {
            UpgradeEntry source = result.getSource();
            send(sender, "source", display(source), source.getGrade(), source.getKey());
        }
        send(sender, "reason." + result.getReasonKey());
        for (int i = 0; i < Math.min(
            MAX_DISPLAYED_CANDIDATES,
            result.getCandidates()
                .size()); i++) {
            UpgradeEntry target = result.getCandidates()
                .get(i);
            send(sender, "target", i + 1, display(target), target.getGrade(), target.getKey());
        }
        if (result.getCandidates()
            .size() > MAX_DISPLAYED_CANDIDATES) {
            send(
                sender,
                "more",
                result.getCandidates()
                    .size() - MAX_DISPLAYED_CANDIDATES);
        }
        if (result.skipsTier()) send(sender, "gap");
    }

    private String display(UpgradeEntry entry) {
        ItemStack item = detector.getTargetItem(entry);
        return item == null ? entry.getKey() : item.getDisplayName();
    }

    private static void send(ICommandSender sender, String key, Object... args) {
        sender.addChatMessage(new ChatComponentTranslation("factoryautomation.command." + key, args));
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "inspect", "held", "status") : null;
    }
}
