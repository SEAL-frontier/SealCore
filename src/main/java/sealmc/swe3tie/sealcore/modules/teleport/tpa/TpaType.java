package sealmc.swe3tie.sealcore.modules.teleport.tpa;

/**
 * Direction of a TPA request.
 */
public enum TpaType {
    /** Sender requests to teleport to receiver. */
    TPA,
    /** Sender requests receiver to teleport to sender. */
    TPAHERE
}
