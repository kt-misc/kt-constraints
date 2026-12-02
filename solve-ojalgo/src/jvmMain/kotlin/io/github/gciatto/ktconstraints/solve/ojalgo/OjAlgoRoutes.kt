package io.github.gciatto.ktconstraints.solve.ojalgo

import io.github.gciatto.ktconstraints.solve.SolverCapability
import io.github.gciatto.ktconstraints.solve.SolverDescriptor

/** Route identities for the JVM ojAlgo adapter. */
object OjAlgoRoutes {
    /** `ojalgo/direct`: floating-point LP, MILP and convex quadratic optimization on the JVM. */
    @JvmField
    val DIRECT: SolverDescriptor =
        SolverDescriptor(
            "ojalgo",
            "direct",
            setOf(
                SolverCapability.SATISFACTION,
                SolverCapability.OPTIMIZATION,
                SolverCapability.INTEGER_ARITHMETIC,
                SolverCapability.REAL_ARITHMETIC,
                SolverCapability.FLOATING_POINT_REALS,
                SolverCapability.CONVEX_QP,
                SolverCapability.CONVEX_MIQP,
            ),
        )
}
