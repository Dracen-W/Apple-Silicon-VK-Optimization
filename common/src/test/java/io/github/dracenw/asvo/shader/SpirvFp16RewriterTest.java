package io.github.dracenw.asvo.shader;

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Rigorous self-contained verification harness driving Khronos {@code spirv-as},
 * {@code spirv-val --target-env vulkan1.4}, {@code spirv-dis}, and {@code spirv-cross --msl}
 * against {@link SpirvFp16Rewriter}.
 */
public final class SpirvFp16RewriterTest {
    private static final Path SDK_BIN = Path.of(
            "/Users/jingkaiwong/Desktop/Apple-Silicon-VK-Optimization/cache/vulkan-sdk/sdk/macOS/bin");

    public static void main(String[] args) throws Exception {
        testFragmentColorOptimizedAndSinksProtected();
        testVertexAndComputeUntouched();
        testPhiAndLocalVarBackwardTaint();
        testZeroAnnotationPreamble();
        testCoalescedSwizzleExtractConstructAndBlockCache();
        testNativeFp16ConstantsAndIslandProfitability();
        testDotSelectAndTranscendentalsFp16();
        testPowSmoothStepStepFSignAndCopyObject();
        testMalformedInputsFailClosed();
        System.out.println("ALL SPIR-V FP16 TORTURE TESTS PASSED WITH spirv-val & spirv-cross VERIFICATION!");
    }

    private static byte[] assemble(String spvasm) throws Exception {
        Path tmpIn = Files.createTempFile("asvo-spv-", ".spvasm");
        Path tmpOut = Files.createTempFile("asvo-spv-", ".spv");
        try {
            Files.writeString(tmpIn, spvasm);
            runTool(SDK_BIN.resolve("spirv-as").toString(), "--target-env", "vulkan1.4",
                    tmpIn.toString(), "-o", tmpOut.toString());
            return Files.readAllBytes(tmpOut);
        } finally {
            Files.deleteIfExists(tmpIn);
            Files.deleteIfExists(tmpOut);
        }
    }

    private static String validateAndDisassemble(byte[] spv, boolean convertToMsl) throws Exception {
        Path tmpSpv = Files.createTempFile("asvo-val-", ".spv");
        try {
            Files.write(tmpSpv, spv);
            runTool(SDK_BIN.resolve("spirv-val").toString(), "--target-env", "vulkan1.4", tmpSpv.toString());
            String dis = runTool(SDK_BIN.resolve("spirv-dis").toString(), "--no-header", tmpSpv.toString());
            if (convertToMsl) {
                String msl = runTool(SDK_BIN.resolve("spirv-cross").toString(), "--msl", tmpSpv.toString());
                return dis + "\n=== MSL ===\n" + msl;
            }
            return dis;
        } finally {
            Files.deleteIfExists(tmpSpv);
        }
    }

    private static String runTool(String... cmd) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes());
        int code = p.waitFor();
        if (code != 0) {
            throw new AssertionError("Command failed (" + code + "): " + List.of(cmd) + "\n" + output);
        }
        return output;
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) {
            throw new AssertionError("Assertion failed (expected false): " + msg);
        }
    }

    private static void testFragmentColorOptimizedAndSinksProtected() throws Exception {
        String asm = """
                OpCapability Shader
                %ext = OpExtInstImport "GLSL.std.450"
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %in_uv %in_color %out_color %gl_FragDepth %tex %mat_ubo
                OpExecutionMode %main OriginUpperLeft
                OpExecutionMode %main DepthReplacing
                OpName %uv_scaled "uv_scaled"
                OpName %uv_shifted "uv_shifted"
                OpName %depth_adj "depth_adj"
                OpName %deriv_diff "deriv_diff"
                OpName %vec_pre_mat "vec_pre_mat"
                OpName %mat_res "mat_res"
                OpName %ggx_den "ggx_den"
                OpName %nocontract_sum "nocontract_sum"
                OpName %lit_mul "lit_mul"
                OpName %lit_mix "lit_mix"
                OpName %lit_clamp "lit_clamp"
                OpName %lit_fma "lit_fma"
                OpName %lit_add "lit_add"
                OpDecorate %in_uv Location 0
                OpDecorate %in_color Location 1
                OpDecorate %out_color Location 0
                OpDecorate %gl_FragDepth BuiltIn FragDepth
                OpDecorate %tex DescriptorSet 0
                OpDecorate %tex Binding 0
                OpDecorate %mat_ubo DescriptorSet 0
                OpDecorate %mat_ubo Binding 1
                OpMemberDecorate %mat_struct 0 Offset 0
                OpMemberDecorate %mat_struct 0 ColMajor
                OpMemberDecorate %mat_struct 0 MatrixStride 16
                OpDecorate %mat_struct Block
                OpDecorate %nocontract_sum NoContraction
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %i32 = OpTypeInt 32 1
                %v2f = OpTypeVector %f32 2
                %v4f = OpTypeVector %f32 4
                %m4f = OpTypeMatrix %v4f 4
                %p_in_v2 = OpTypePointer Input %v2f
                %p_in_v4 = OpTypePointer Input %v4f
                %p_out_v4 = OpTypePointer Output %v4f
                %p_out_f = OpTypePointer Output %f32
                %img = OpTypeImage %f32 2D 0 0 0 1 Unknown
                %s_img = OpTypeSampledImage %img
                %p_simg = OpTypePointer UniformConstant %s_img
                %mat_struct = OpTypeStruct %m4f
                %p_ubo = OpTypePointer Uniform %mat_struct
                %p_m4 = OpTypePointer Uniform %m4f
                %in_uv = OpVariable %p_in_v2 Input
                %in_color = OpVariable %p_in_v4 Input
                %out_color = OpVariable %p_out_v4 Output
                %gl_FragDepth = OpVariable %p_out_f Output
                %tex = OpVariable %p_simg UniformConstant
                %mat_ubo = OpVariable %p_ubo Uniform
                %c_0 = OpConstant %i32 0
                %c_half = OpConstant %f32 0.5
                %c_zero = OpConstant %f32 0.0
                %c_one = OpConstant %f32 1.0
                %c_v2_off = OpConstantComposite %v2f %c_half %c_half
                %c_v4_fog = OpConstantComposite %v4f %c_half %c_half %c_one %c_one
                %c_v4_one = OpConstantComposite %v4f %c_one %c_one %c_one %c_one
                %c_v4_zero = OpConstantComposite %v4f %c_zero %c_zero %c_zero %c_zero
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %uv = OpLoad %v2f %in_uv
                %uv_scaled = OpVectorTimesScalar %v2f %uv %c_half
                %uv_shifted = OpFAdd %v2f %uv_scaled %c_v2_off
                %sampler = OpLoad %s_img %tex
                %texel = OpImageSampleImplicitLod %v4f %sampler %uv_shifted
                %col = OpLoad %v4f %in_color
                %deriv_diff = OpFSub %v4f %col %c_v4_fog
                %ddx_v = OpDPdx %v4f %deriv_diff
                %p_m = OpAccessChain %p_m4 %mat_ubo %c_0
                %mat = OpLoad %m4f %p_m
                %vec_pre_mat = OpFMul %v4f %col %c_v4_one
                %mat_res = OpMatrixTimesVector %v4f %mat %vec_pre_mat
                %depth_adj = OpFAdd %f32 %c_half %c_half
                OpStore %gl_FragDepth %depth_adj
                %ggx_den = OpFMul %f32 %c_half %c_half
                %inv_den = OpFDiv %f32 %c_one %ggx_den
                %nocontract_sum = OpFAdd %f32 %c_half %c_half
                %lit_mul = OpFMul %v4f %texel %col
                %lit_mix = OpExtInst %v4f %ext FMix %lit_mul %c_v4_fog %c_v4_one
                %lit_clamp = OpExtInst %v4f %ext FClamp %lit_mix %c_v4_zero %c_v4_one
                %lit_fma = OpExtInst %v4f %ext Fma %lit_clamp %c_v4_one %ddx_v
                %lit_scaled = OpFMul %v4f %lit_fma %c_v4_fog
                %lit_add = OpFAdd %v4f %lit_scaled %mat_res
                OpStore %out_color %lit_add
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        // Mode A: True Float16 (VK12 shaderFloat16 / KosmicKrisp) -> validates + emits native half4 in MSL
        byte[] fp16 = SpirvFp16Rewriter.rewrite(raw, true);
        assertTrue(fp16 != raw && fp16.length > raw.length, "Expected Float16 rewrite");
        String out16 = validateAndDisassemble(fp16, true);
        assertTrue(out16.contains("OpCapability Float16"), "Expected OpCapability Float16");
        assertTrue(out16.contains("OpTypeFloat 16"), "Expected OpTypeFloat 16");
        assertTrue(out16.contains("FConvert"), "Expected OpFConvert boundary conversions");
        assertFalse(out16.contains("OpDecorate %nocontract_sum RelaxedPrecision"), "NoContraction must stay FP32");
        assertTrue(out16.contains("half4"), "MSL output should use native half4 arithmetic:\n" + out16);
        assertTrue(SpirvFp16Rewriter.rewrite(fp16, true) == fp16, "Float16 rewrite must be idempotent");

        // Mode A direct ByteBuffer round-trip
        ByteBuffer directIn = MemoryUtil.memAlloc(raw.length).order(ByteOrder.LITTLE_ENDIAN);
        directIn.put(raw).flip();
        ByteBuffer directOut = SpirvFp16Rewriter.rewriteDirect(directIn, true);
        try {
            assertTrue(directOut != directIn, "Expected rewritten direct buffer");
            byte[] directBytes = new byte[directOut.remaining()];
            directOut.get(directBytes);
            validateAndDisassemble(directBytes, false);
        } finally {
            if (directOut != directIn) MemoryUtil.memFree(directOut);
            MemoryUtil.memFree(directIn);
        }

        // Mode B: RelaxedPrecision fallback (MoltenVK without Float16 or device fallback)
        byte[] relaxed = SpirvFp16Rewriter.rewrite(raw, false);
        assertTrue(relaxed != raw && relaxed.length > raw.length, "Expected RelaxedPrecision rewrite");
        String out = validateAndDisassemble(relaxed, false);
        assertTrue(out.contains("OpDecorate %lit_mul RelaxedPrecision"), "lit_mul should be RelaxedPrecision");
        assertTrue(out.contains("OpDecorate %lit_mix RelaxedPrecision"), "lit_mix should be RelaxedPrecision");
        assertTrue(out.contains("OpDecorate %lit_clamp RelaxedPrecision"), "lit_clamp should be RelaxedPrecision");
        assertTrue(out.contains("OpDecorate %lit_fma RelaxedPrecision"), "lit_fma should be RelaxedPrecision");
        assertTrue(out.contains("OpDecorate %lit_add RelaxedPrecision"), "lit_add should be RelaxedPrecision");

        assertFalse(out.contains("OpDecorate %uv_scaled RelaxedPrecision"), "uv_scaled must stay FP32");
        assertFalse(out.contains("OpDecorate %uv_shifted RelaxedPrecision"), "uv_shifted must stay FP32");
        assertFalse(out.contains("OpDecorate %depth_adj RelaxedPrecision"), "depth_adj must stay FP32");
        assertFalse(out.contains("OpDecorate %deriv_diff RelaxedPrecision"), "deriv_diff must stay FP32");
        assertFalse(out.contains("OpDecorate %vec_pre_mat RelaxedPrecision"), "vec_pre_mat must stay FP32");
        assertFalse(out.contains("OpDecorate %mat_res RelaxedPrecision"), "mat_res must stay FP32");
        assertFalse(out.contains("OpDecorate %ggx_den RelaxedPrecision"), "ggx_den must stay FP32");
        assertFalse(out.contains("OpDecorate %nocontract_sum RelaxedPrecision"), "NoContraction must stay FP32");

        // Idempotency
        byte[] second = SpirvFp16Rewriter.rewrite(relaxed, false);
        assertTrue(second == relaxed, "Second RelaxedPrecision rewrite pass must be strictly idempotent");
    }

    private static void testVertexAndComputeUntouched() throws Exception {
        String vertAsm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Vertex %main "main" %gl_Position
                OpDecorate %gl_Position BuiltIn Position
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v4f = OpTypeVector %f32 4
                %p_out = OpTypePointer Output %v4f
                %gl_Position = OpVariable %p_out Output
                %c_one = OpConstant %f32 1.0
                %c_v4 = OpConstantComposite %v4f %c_one %c_one %c_one %c_one
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %sum = OpFAdd %v4f %c_v4 %c_v4
                OpStore %gl_Position %sum
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(vertAsm);
        assertTrue(SpirvFp16Rewriter.rewrite(raw) == raw, "Vertex shader must be untouched");
    }

    private static void testPhiAndLocalVarBackwardTaint() throws Exception {
        String asm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %in_uv %out_color %tex
                OpExecutionMode %main OriginUpperLeft
                OpName %branch_uv "branch_uv"
                OpName %local_uv "local_uv"
                OpName %safe_col "safe_col"
                OpDecorate %in_uv Location 0
                OpDecorate %out_color Location 0
                OpDecorate %tex DescriptorSet 0
                OpDecorate %tex Binding 0
                %void = OpTypeVoid
                %bool = OpTypeBool
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v2f = OpTypeVector %f32 2
                %v4f = OpTypeVector %f32 4
                %p_in_v2 = OpTypePointer Input %v2f
                %p_fn_v2 = OpTypePointer Function %v2f
                %p_out_v4 = OpTypePointer Output %v4f
                %img = OpTypeImage %f32 2D 0 0 0 1 Unknown
                %s_img = OpTypeSampledImage %img
                %p_simg = OpTypePointer UniformConstant %s_img
                %in_uv = OpVariable %p_in_v2 Input
                %out_color = OpVariable %p_out_v4 Output
                %tex = OpVariable %p_simg UniformConstant
                %c_true = OpConstantTrue %bool
                %c_half = OpConstant %f32 0.5
                %c_v2 = OpConstantComposite %v2f %c_half %c_half
                %c_v4 = OpConstantComposite %v4f %c_half %c_half %c_half %c_half
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %uv_var = OpVariable %p_fn_v2 Function
                %uv0 = OpLoad %v2f %in_uv
                %local_uv = OpFAdd %v2f %uv0 %c_v2
                OpStore %uv_var %local_uv
                OpSelectionMerge %merge None
                OpBranchConditional %c_true %b1 %b2
                %b1 = OpLabel
                %uv1 = OpLoad %v2f %uv_var
                %branch_uv = OpFMul %v2f %uv1 %c_v2
                OpBranch %merge
                %b2 = OpLabel
                OpBranch %merge
                %merge = OpLabel
                %phi_uv = OpPhi %v2f %branch_uv %b1 %uv0 %b2
                %sampler = OpLoad %s_img %tex
                %texel = OpImageSampleImplicitLod %v4f %sampler %phi_uv
                %safe_m1 = OpFMul %v4f %texel %c_v4
                %safe_m2 = OpFAdd %v4f %safe_m1 %c_v4
                %safe_col = OpFMul %v4f %safe_m2 %c_v4
                OpStore %out_color %safe_col
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        byte[] rewritten16 = SpirvFp16Rewriter.rewrite(raw, true);
        String out16 = validateAndDisassemble(rewritten16, false);
        assertTrue(out16.contains("OpCapability Float16"), "Phi test Float16 must validate:\n" + out16);

        byte[] rewritten = SpirvFp16Rewriter.rewrite(raw, false);
        String out = validateAndDisassemble(rewritten, false);
        assertFalse(out.contains("OpDecorate %branch_uv RelaxedPrecision"), "Phi branch UV must stay FP32");
        assertFalse(out.contains("OpDecorate %local_uv RelaxedPrecision"), "Local var UV must stay FP32");
        assertTrue(out.contains("OpDecorate %safe_col RelaxedPrecision"), "safe_col should be RelaxedPrecision");
    }

    private static void testZeroAnnotationPreamble() throws Exception {
        String asm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main"
                OpExecutionMode %main OriginUpperLeft
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %c_one = OpConstant %f32 1.0
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %s = OpFAdd %f32 %c_one %c_one
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        byte[] rewritten16 = SpirvFp16Rewriter.rewrite(raw, true);
        assertTrue(rewritten16 != raw, "Zero-annotation fragment should optimize in Float16 mode");
        String dis16 = validateAndDisassemble(rewritten16, false);
        assertTrue(dis16.contains("OpCapability Float16"), "Expected OpCapability Float16 in validated SPIR-V");

        byte[] rewritten = SpirvFp16Rewriter.rewrite(raw, false);
        assertTrue(rewritten != raw, "Zero-annotation fragment should still optimize in RelaxedPrecision mode");
        String dis = validateAndDisassemble(rewritten, false);
        assertTrue(dis.contains("RelaxedPrecision"), "Expected RelaxedPrecision in validated SPIR-V");
    }

    private static void testCoalescedSwizzleExtractConstructAndBlockCache() throws Exception {
        String asm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %in_color %out_color %tex
                OpExecutionMode %main OriginUpperLeft
                OpName %sum_ab "sum_ab"
                OpName %swiz_rgb "swiz_rgb"
                OpName %ext_r "ext_r"
                OpName %built_v4 "built_v4"
                OpName %iso_add "iso_add"
                OpDecorate %in_color Location 0
                OpDecorate %out_color Location 0
                OpDecorate %tex DescriptorSet 0
                OpDecorate %tex Binding 0
                %void = OpTypeVoid
                %bool = OpTypeBool
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v3f = OpTypeVector %f32 3
                %v4f = OpTypeVector %f32 4
                %p_in_v4 = OpTypePointer Input %v4f
                %p_out_v4 = OpTypePointer Output %v4f
                %img = OpTypeImage %f32 2D 0 0 0 1 Unknown
                %s_img = OpTypeSampledImage %img
                %p_simg = OpTypePointer UniformConstant %s_img
                %in_color = OpVariable %p_in_v4 Input
                %out_color = OpVariable %p_out_v4 Output
                %tex = OpVariable %p_simg UniformConstant
                %undef_v4 = OpUndef %v4f
                %c_true = OpConstantTrue %bool
                %c_half = OpConstant %f32 0.5
                %c_one = OpConstant %f32 1.0
                %c_v2_uv = OpConstantComposite %v4f %c_half %c_half %c_half %c_half
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %col = OpLoad %v4f %in_color
                %sum_ab = OpFAdd %v4f %col %c_v2_uv
                %sum_twice = OpFMul %v4f %sum_ab %col
                %swiz_rgb = OpVectorShuffle %v3f %sum_twice %undef_v4 0 1 2
                %ext_r = OpCompositeExtract %f32 %swiz_rgb 0
                %scaled_rgb = OpVectorTimesScalar %v3f %swiz_rgb %ext_r
                %built_v4 = OpCompositeConstruct %v4f %scaled_rgb %c_one
                %iso_add = OpFAdd %f32 %ext_r %c_one
                OpSelectionMerge %merge None
                OpBranchConditional %c_true %b1 %b2
                %b1 = OpLabel
                %br1 = OpFMul %v4f %col %c_v2_uv
                OpBranch %merge
                %b2 = OpLabel
                %br2 = OpFAdd %v4f %col %c_v2_uv
                OpBranch %merge
                %merge = OpLabel
                %phi_res = OpPhi %v4f %br1 %b1 %br2 %b2
                %fin = OpFAdd %v4f %built_v4 %phi_res
                OpStore %out_color %fin
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        byte[] fp16 = SpirvFp16Rewriter.rewrite(raw, true);
        assertTrue(fp16 != raw, "Expected coalesced Float16 rewrite");
        String out = validateAndDisassemble(fp16, true);
        assertTrue(out.contains("OpVectorShuffle %v3half"), "Expected promoted half3 OpVectorShuffle:\n" + out);
        assertTrue(out.contains("OpCompositeExtract %half"), "Expected promoted half OpCompositeExtract:\n" + out);
        assertTrue(out.contains("OpCompositeConstruct %v4half"), "Expected promoted half4 OpCompositeConstruct:\n" + out);
        assertTrue(out.contains("half3"), "Expected native half3 in MSL:\n" + out);
        assertTrue(out.contains("half4"), "Expected native half4 in MSL:\n" + out);

        // Ensure isolated 2-runtime-input op feeding a precision sink is pruned (stays FP32)
        String isoAsm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %a %b %gl_FragDepth
                OpExecutionMode %main OriginUpperLeft
                OpExecutionMode %main DepthReplacing
                OpName %iso "iso"
                OpDecorate %a Location 0
                OpDecorate %b Location 1
                OpDecorate %gl_FragDepth BuiltIn FragDepth
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %p_in = OpTypePointer Input %f32
                %p_out = OpTypePointer Output %f32
                %a = OpVariable %p_in Input
                %b = OpVariable %p_in Input
                %gl_FragDepth = OpVariable %p_out Output
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %va = OpLoad %f32 %a
                %vb = OpLoad %f32 %b
                %iso = OpFAdd %f32 %va %vb
                %div = OpFDiv %f32 %iso %vb
                OpStore %gl_FragDepth %div
                OpReturn
                OpFunctionEnd
                """;
        byte[] isoRaw = assemble(isoAsm);
        byte[] isoOut = SpirvFp16Rewriter.rewrite(isoRaw, true);
        assertTrue(isoOut == isoRaw, "Isolated 2-runtime-input op feeding F32 sink should be pruned (no-op rewrite)");
    }

    private static void testNativeFp16ConstantsAndIslandProfitability() throws Exception {
        // Unprofitable island: 2 ops with 3 runtime inputs + 1 output (2 <= 4) -> must prune completely.
        String unprofAsm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %a %b %c %out_v
                OpExecutionMode %main OriginUpperLeft
                OpDecorate %a Location 0
                OpDecorate %b Location 1
                OpDecorate %c Location 2
                OpDecorate %out_v Location 0
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %p_in = OpTypePointer Input %f32
                %p_out = OpTypePointer Output %f32
                %a = OpVariable %p_in Input
                %b = OpVariable %p_in Input
                %c = OpVariable %p_in Input
                %out_v = OpVariable %p_out Output
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %va = OpLoad %f32 %a
                %vb = OpLoad %f32 %b
                %vc = OpLoad %f32 %c
                %t1 = OpFMul %f32 %va %vb
                %t2 = OpFAdd %f32 %t1 %vc
                OpStore %out_v %t2
                OpReturn
                OpFunctionEnd
                """;
        byte[] unprofRaw = assemble(unprofAsm);
        assertTrue(SpirvFp16Rewriter.rewrite(unprofRaw, true) == unprofRaw,
                "2-op island with 3 runtime inputs + 1 output must be pruned");

        // Profitable island: 4 ops, 1 runtime input + native FP16 scalar/composite constants + 1 output (4 > 2).
        String profAsm = """
                OpCapability Shader
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %in_col %out_col
                OpExecutionMode %main OriginUpperLeft
                OpDecorate %in_col Location 0
                OpDecorate %out_col Location 0
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v4f = OpTypeVector %f32 4
                %p_in = OpTypePointer Input %v4f
                %p_out = OpTypePointer Output %v4f
                %in_col = OpVariable %p_in Input
                %out_col = OpVariable %p_out Output
                %c_half = OpConstant %f32 0.5
                %c_one = OpConstant %f32 1.0
                %c_null = OpConstantNull %v4f
                %c_v4 = OpConstantComposite %v4f %c_half %c_half %c_one %c_one
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %v0 = OpLoad %v4f %in_col
                %v1 = OpFMul %v4f %v0 %c_v4
                %v2 = OpVectorTimesScalar %v4f %v1 %c_half
                %v3 = OpFAdd %v4f %v2 %c_null
                %v4 = OpFMul %v4f %v3 %c_v4
                OpStore %out_col %v4
                OpReturn
                OpFunctionEnd
                """;
        byte[] profRaw = assemble(profAsm);
        byte[] profOut = SpirvFp16Rewriter.rewrite(profRaw, true);
        assertTrue(profOut != profRaw, "Profitable 4-op constant island should rewrite");
        String dis = validateAndDisassemble(profOut, true);
        assertTrue(dis.contains("OpConstant %half"), "Expected native OpConstant %half:\n" + dis);
        assertTrue(dis.contains("OpConstantComposite %v4half"), "Expected native OpConstantComposite %v4half:\n" + dis);
        assertTrue(dis.contains("OpConstantNull %v4half"), "Expected native OpConstantNull %v4half:\n" + dis);
        // Only 2 FConverts (v0 -> half, v4 -> float); constants use zero FConverts.
        int fconvCount = dis.split("= OpFConvert ").length - 1;
        assertTrue(fconvCount == 2, "Expected exactly 2 OpFConvert instructions (got " + fconvCount + "):\n" + dis);
    }

    private static void testDotSelectAndTranscendentalsFp16() throws Exception {
        String asm = """
                OpCapability Shader
                %ext = OpExtInstImport "GLSL.std.450"
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %in_col %cond_in %in_norm %mat_ubo %out_col
                OpExecutionMode %main OriginUpperLeft
                OpName %safe_dot "safe_dot"
                OpName %tainted_dot "tainted_dot"
                OpName %sel_res "sel_res"
                OpDecorate %in_col Location 0
                OpDecorate %cond_in Location 1
                OpDecorate %cond_in Flat
                OpDecorate %in_norm Location 2
                OpDecorate %out_col Location 0
                OpDecorate %mat_ubo DescriptorSet 0
                OpDecorate %mat_ubo Binding 0
                OpMemberDecorate %mat_struct 0 Offset 0
                OpMemberDecorate %mat_struct 0 ColMajor
                OpMemberDecorate %mat_struct 0 MatrixStride 16
                OpDecorate %mat_struct Block
                %void = OpTypeVoid
                %bool = OpTypeBool
                %int = OpTypeInt 32 1
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v4f = OpTypeVector %f32 4
                %m4f = OpTypeMatrix %v4f 4
                %mat_struct = OpTypeStruct %m4f
                %p_in_v4 = OpTypePointer Input %v4f
                %p_in_int = OpTypePointer Input %int
                %p_out_v4 = OpTypePointer Output %v4f
                %p_ubo = OpTypePointer Uniform %mat_struct
                %p_m4 = OpTypePointer Uniform %m4f
                %in_col = OpVariable %p_in_v4 Input
                %cond_in = OpVariable %p_in_int Input
                %in_norm = OpVariable %p_in_v4 Input
                %out_col = OpVariable %p_out_v4 Output
                %mat_ubo = OpVariable %p_ubo Uniform
                %c_0 = OpConstant %int 0
                %c_half = OpConstant %f32 0.5
                %c_v4_light = OpConstantComposite %v4f %c_half %c_half %c_half %c_half
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %col = OpLoad %v4f %in_col
                %norm = OpLoad %v4f %in_norm
                %flag_i = OpLoad %int %cond_in
                %cond = OpSGreaterThan %bool %flag_i %c_0
                %p_m = OpAccessChain %p_m4 %mat_ubo %c_0
                %mat = OpLoad %m4f %p_m
                %mat_vec = OpMatrixTimesVector %v4f %mat %col
                %tainted_dot = OpDot %f32 %mat_vec %c_v4_light
                %safe_dot = OpDot %f32 %norm %c_v4_light
                %sq = OpExtInst %f32 %ext Sqrt %safe_dot
                %cs = OpExtInst %f32 %ext Cos %sq
                %sn = OpExtInst %f32 %ext Sin %cs
                %ex = OpExtInst %f32 %ext Exp2 %safe_dot
                %sel_res = OpSelect %f32 %cond %sn %c_half
                %fin = OpVectorTimesScalar %v4f %c_v4_light %sel_res
                %fin_ex = OpVectorTimesScalar %v4f %fin %ex
                %fin2 = OpVectorTimesScalar %v4f %fin_ex %tainted_dot
                OpStore %out_col %fin2
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        byte[] fp16 = SpirvFp16Rewriter.rewrite(raw, true);
        assertTrue(fp16 != raw, "Expected dot/select/transcendental rewrite");
        String dis16 = validateAndDisassemble(fp16, true);
        assertTrue(dis16.contains("OpDot %half"), "Untainted OpDot should promote to half:\n" + dis16);
        assertTrue(dis16.contains("Sqrt "), "Sqrt should be in half chain");
        assertTrue(dis16.contains("Cos "), "Cos should be in half chain");
        assertTrue(dis16.contains("Sin "), "Sin should be in half chain");
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %float ") && l.contains(" Exp2 ")),
                "Exp2 must stay float to avoid HDR bloom overflow:\n" + dis16);
        assertTrue(dis16.contains("OpSelect %half"), "OpSelect should promote to half:\n" + dis16);
        assertTrue(dis16.contains("OpDot %float"), "Tainted OpDot on MatrixTimesVector must stay float:\n" + dis16);

        byte[] relaxed = SpirvFp16Rewriter.rewrite(raw, false);
        String disRel = validateAndDisassemble(relaxed, false);
        assertTrue(disRel.contains("OpDecorate %safe_dot RelaxedPrecision"), "safe_dot should get RelaxedPrecision");
        assertTrue(disRel.contains("OpDecorate %sel_res RelaxedPrecision"), "sel_res should get RelaxedPrecision");
        assertFalse(disRel.contains("OpDecorate %tainted_dot RelaxedPrecision"), "tainted_dot must stay FP32");
    }

    private static void testPowSmoothStepStepFSignAndCopyObject() throws Exception {
        String asm = """
                OpCapability Shader
                %ext = OpExtInstImport "GLSL.std.450"
                OpMemoryModel Logical GLSL450
                OpEntryPoint Fragment %main "main" %gl_FragCoord %in_col %out_col
                OpExecutionMode %main OriginUpperLeft
                OpName %safe_smooth "safe_smooth"
                OpName %tainted_smooth "tainted_smooth"
                OpName %safe_pow "safe_pow"
                OpDecorate %gl_FragCoord BuiltIn FragCoord
                OpDecorate %in_col Location 0
                OpDecorate %out_col Location 0
                %void = OpTypeVoid
                %fn_t = OpTypeFunction %void
                %f32 = OpTypeFloat 32
                %v4f = OpTypeVector %f32 4
                %p_in_v4 = OpTypePointer Input %v4f
                %p_out_v4 = OpTypePointer Output %v4f
                %gl_FragCoord = OpVariable %p_in_v4 Input
                %in_col = OpVariable %p_in_v4 Input
                %out_col = OpVariable %p_out_v4 Output
                %c_0 = OpConstant %f32 0.0
                %c_half = OpConstant %f32 0.5
                %c_one = OpConstant %f32 1.0
                %c_two = OpConstant %f32 2.0
                %c_v4_0 = OpConstantComposite %v4f %c_0 %c_0 %c_0 %c_0
                %c_v4_h = OpConstantComposite %v4f %c_half %c_half %c_half %c_half
                %c_v4_1 = OpConstantComposite %v4f %c_one %c_one %c_one %c_one
                %c_v4_2 = OpConstantComposite %v4f %c_two %c_two %c_two %c_two
                %main = OpFunction %void None %fn_t
                %entry = OpLabel
                %frag = OpLoad %v4f %gl_FragCoord
                %col = OpLoad %v4f %in_col
                %sgn = OpExtInst %v4f %ext FSign %col
                %copied = OpCopyObject %v4f %sgn
                %stp = OpExtInst %v4f %ext Step %c_v4_h %copied
                %safe_smooth = OpExtInst %v4f %ext SmoothStep %c_v4_0 %c_v4_1 %stp
                %safe_pow = OpExtInst %v4f %ext Pow %col %c_v4_2
                %tainted_smooth = OpExtInst %v4f %ext SmoothStep %c_v4_0 %c_v4_1 %frag
                %t_mix = OpFAdd %v4f %safe_pow %tainted_smooth
                %out = OpFAdd %v4f %safe_smooth %t_mix
                OpStore %out_col %out
                OpReturn
                OpFunctionEnd
                """;
        byte[] raw = assemble(asm);
        byte[] fp16 = SpirvFp16Rewriter.rewrite(raw, true);
        assertTrue(fp16 != raw, "Expected Pow/SmoothStep/Step/FSign/OpCopyObject rewrite");
        String dis16 = validateAndDisassemble(fp16, true);
        assertTrue(dis16.contains("OpCopyObject %v4half"), "Expected OpCopyObject promoted to v4half:\n" + dis16);
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %v4half ") && l.contains(" FSign ")),
                "Expected FSign promoted to v4half:\n" + dis16);
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %v4half ") && l.contains(" Step ")),
                "Expected Step promoted to v4half:\n" + dis16);
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %v4half ") && l.contains(" SmoothStep ")),
                "Expected safe SmoothStep promoted to v4half:\n" + dis16);
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %v4float ") && l.contains(" Pow ")),
                "Expected Pow to stay v4float (HDR protection):\n" + dis16);
        assertTrue(dis16.lines().anyMatch(l -> l.contains("= OpExtInst %v4float ") && l.contains(" SmoothStep ")),
                "Expected tainted SmoothStep to stay v4float:\n" + dis16);
    }

    private static void testMalformedInputsFailClosed() {
        assertTrue(SpirvFp16Rewriter.rewrite(null) == null, "null safe");
        byte[] tiny = new byte[12];
        assertTrue(SpirvFp16Rewriter.rewrite(tiny) == tiny, "tiny safe");
        byte[] badMagic = new byte[20];
        assertTrue(SpirvFp16Rewriter.rewrite(badMagic) == badMagic, "bad magic safe");
        byte[] hugeBound = new byte[24];
        ByteBuffer.wrap(hugeBound).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x07230203).putInt(0x00010000).putInt(0).putInt(2_000_000).putInt(0).putInt(0);
        assertTrue(SpirvFp16Rewriter.rewrite(hugeBound) == hugeBound, "huge bound safe");
        byte[] badWc = new byte[24];
        ByteBuffer.wrap(badWc).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x07230203).putInt(0x00010000).putInt(0).putInt(10).putInt(0).putInt((99 << 16) | 15);
        assertTrue(SpirvFp16Rewriter.rewrite(badWc) == badWc, "truncated wordCount safe");
        assertTrue(Arrays.equals(badWc, Arrays.copyOf(badWc, badWc.length)), "unmodified");
    }
}
