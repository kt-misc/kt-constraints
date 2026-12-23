package io.github.gciatto.ktconstraints.solve.ojalgo;

import io.github.gciatto.ktconstraints.solve.ConstraintSolver;

/** Compiled Java consumer of the public backend and route descriptor. */
public final class OjAlgoJavaSmoke {
    private OjAlgoJavaSmoke() { }

    /** Creates and closes a solver through Java, returning its route ID. */
    public static String descriptorId() throws Exception {
        OjAlgoBackend backend = new OjAlgoBackend();
        ConstraintSolver solver = backend.createSolver();
        try {
            if (!backend.availability().getAvailable() || !solver.getDescriptor().equals(OjAlgoRoutes.DIRECT)) {
                throw new IllegalStateException("Unavailable or mismatched ojAlgo route");
            }
            return solver.getDescriptor().getId();
        } finally {
            solver.close();
        }
    }
}
