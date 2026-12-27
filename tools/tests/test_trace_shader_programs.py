"""summarize-trace.py names each shader_compile slice by its draw op (roadmap A2g)."""
import ast
import pathlib
import unittest

SCRIPT = pathlib.Path(__file__).resolve().parents[1] / "performance" / "summarize-trace.py"


def load_shader_program():
    # The script runs a trace on import, so only its pure helper is taken out and executed.
    tree = ast.parse(SCRIPT.read_text())
    keep = [n for n in tree.body if (isinstance(n, ast.FunctionDef) and n.name == "shader_program")
            or (isinstance(n, ast.Assign) and any(getattr(t, "id", "") == "SHADER_SLICE" for t in n.targets))]
    namespace = {}
    exec(compile(ast.Module(body=keep, type_ignores=[]), str(SCRIPT), "exec"), namespace)
    return namespace["shader_program"]


class ShaderProgramTest(unittest.TestCase):
    def setUp(self):
        self.program = load_shader_program()

    def test_nearest_op_ancestor_names_the_program(self):
        self.assertEqual("DrawAtlasPathOp", self.program(
            ["DrawFrames", "flush commands", "OpsTask::onExecute", "DrawAtlasPathOp", "cache_miss"]))
        self.assertEqual("FillRectOp", self.program(["AAConvexPathOp", "FillRectOp"]))

    def test_without_an_op_the_nearest_other_slice_is_used(self):
        self.assertEqual("flush commands", self.program(["DrawFrames", "flush commands", "cache_miss"]))
        self.assertEqual("?", self.program([]))


if __name__ == "__main__":
    unittest.main()
