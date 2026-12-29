package storm.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

public final class KillAura {

    public boolean enabled = false;

    // ==== НАСТРОЙКИ ====
    public float range = 3.8f;          // радиус удара
    public float fov = 360.0f;          // сектор обзора в градусах (360 = круговой)
    public boolean visCheck = false;    // бить только если видно цель
    public boolean ignoreInvisible = true;
    public boolean rotate = true;       // доворачивать камеру
    public float smooth = 3.0f;         // плавность доворота (1 = мгновенно, 6+ = плавно)
    public boolean useCooldown = true;  // ждать перезарядку атаки 1.9+
    public int cps = 10;                // CPS, если useCooldown = false
    public float cooldownThreshold = 0.95f; // порог готовности удара (0..1)

    private long lastAttackMs = 0L;
    private PlayerEntity currentTarget = null;

    public PlayerEntity getTarget() {
        return currentTarget;
    }

    public void tick() {
        if (!enabled) {
            currentTarget = null;
            return;
        }

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null || mc.interactionManager == null) {
            currentTarget = null;
            return;
        }

        PlayerEntity target = findTarget(mc);
        currentTarget = target;
        if (target == null) return;

        if (rotate) {
            applyRotation(mc, target);
        }

        if (canAttack(mc)) {
            mc.interactionManager.attackEntity(mc.player, target);
            mc.player.swingHand(Hand.MAIN_HAND);
            lastAttackMs = System.currentTimeMillis();
        }
    }

    private PlayerEntity findTarget(MinecraftClient mc) {
        PlayerEntity best = null;
        double bestScore = Double.MAX_VALUE;

        Vec3d eye = mc.player.getEyePos();
        Vec3d look = mc.player.getRotationVec(1.0f);
        double halfFov = fov * 0.5;

        for (PlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player || !p.isAlive()) continue;

            double dist = mc.player.distanceTo(p);
            if (dist > range) continue;

            if (ignoreInvisible && p.isInvisible()) continue;
            if (visCheck && !mc.player.canSee(p)) continue;

            if (fov < 360.0f) {
                Vec3d dir = p.getEyePos().subtract(eye);
                if (dir.lengthSquared() > 1.0e-6) {
                    dir = dir.normalize();
                    double dot = look.dotProduct(dir);
                    double angle = Math.toDegrees(Math.acos(MathHelper.clamp(dot, -1.0, 1.0)));
                    if (angle > halfFov) continue;
                }
            }

            // приоритет: ближний по дистанции + легкий штраф за угол
            double score = dist;
            if (fov < 360.0f) {
                Vec3d d = p.getEyePos().subtract(eye).normalize();
                double dot = look.dotProduct(d);
                double angle = Math.toDegrees(Math.acos(MathHelper.clamp(dot, -1.0, 1.0)));
                score += angle * 0.02;
            }

            if (score < bestScore) {
                bestScore = score;
                best = p;
            }
        }
        return best;
    }

    private void applyRotation(MinecraftClient mc, PlayerEntity target) {
        Vec3d eye = mc.player.getEyePos();
        Vec3d aimPoint = target.getPos().add(0.0, target.getHeight() * 0.7, 0.0);

        double dx = aimPoint.x - eye.x;
        double dy = aimPoint.y - eye.y;
        double dz = aimPoint.z - eye.z;
        double horiz = Math.hypot(dx, dz);

        float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, horiz));

        float deltaYaw = MathHelper.wrapDegrees(targetYaw - mc.player.getYaw());
        float deltaPitch = targetPitch - mc.player.getPitch();

        float s = Math.max(1.0f, smooth);
        float newYaw = mc.player.getYaw() + deltaYaw / s;
        float newPitch = MathHelper.clamp(mc.player.getPitch() + deltaPitch / s, -90.0f, 90.0f);

        mc.player.setYaw(newYaw);
        mc.player.setPitch(newPitch);
    }

    private boolean canAttack(MinecraftClient mc) {
        long now = System.currentTimeMillis();

        if (useCooldown) {
            float cd = mc.player.getAttackCooldownProgress(0.5f);
            if (cd < cooldownThreshold) return false;
            // дополнительно не спамим чаще, чем раз в 50 мс
            return now - lastAttackMs >= 50L;
        } else {
            long delay = 1000L / Math.max(1, cps);
            return now - lastAttackMs >= delay;
        }
    }
}