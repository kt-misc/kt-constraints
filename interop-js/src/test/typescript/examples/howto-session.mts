import { ModelBuilder, int, loadKotlin, loadZ3 } from "kt-constraints-interop-js";
import type { Example } from "./example.mjs";

export const example: Example = {
    name: "how-to-session",
    async run(log) {
        const backend = await loadZ3();
        const solver = backend.createSolver();
        try {
            // --8<-- [start:session]
            const builder = new ModelBuilder();
            const x = builder.intVar("x", 0n, 3n);
            builder.add(x.ge(int(1)));
            const session = solver.openSession(builder.build());
            try {
                const before = session.push();
                session.add(x.eq(int(0)));
                if ((await session.check()).status !== "UNSATISFIABLE") throw new Error("Expected contradiction");
                session.popTo(before);
                const impossible = x.lt(int(1));
                const checked = await session.check([impossible]);
                if (!checked.unsatCore?.includes(impossible)) throw new Error("Expected assumption in core");
                if ((await session.check()).status !== "SATISFIABLE") throw new Error("Expected restored assertions");
            } finally {
                session.close();
            }
            // --8<-- [end:session]
        } finally {
            solver.close();
            backend.close();
        }
        const kotlin = await loadKotlin();
        const optimizer = kotlin.createSolver();
        try {
            // --8<-- [start:session-optimization]
            const builder = new ModelBuilder();
            const x = builder.intVar("x", 0n, 9n);
            const y = builder.intVar("y", 0n, 9n);
            builder.add(x.plus(y).le(int(12)));
            const goal = x.times(int(2)).plus(y);
            const session = optimizer.openSession(builder.build());
            try {
                if ((await session.maximizeWithOptions(goal, [], {timeoutMillis: 10000})).objective !== 21n) throw new Error("Expected 21");
                const before = session.push();
                session.add(y.ge(int(5)));
                if ((await session.maximize(goal)).objective !== 19n) throw new Error("Expected 19 in the frame");
                session.popTo(before);
                if ((await session.maximize(goal, [x.le(int(4))])).objective !== 16n) throw new Error("Expected 16");
                if ((await session.maximize(goal)).objective !== 21n) throw new Error("Expected 21 again");
                const z = session.intVar("z", 3n, 9n); // declared in the current frame
                session.add(z.le(x));
                if ((await session.minimize(x)).objective !== 3n) throw new Error("Expected 3 with z <= x");
            } finally {
                session.close();
            }
            // --8<-- [end:session-optimization]
            log("passed");
        } finally {
            optimizer.close();
            kotlin.close();
        }
    },
};
