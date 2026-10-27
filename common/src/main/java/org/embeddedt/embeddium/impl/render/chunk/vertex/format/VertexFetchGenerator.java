package org.embeddedt.embeddium.impl.render.chunk.vertex.format;

import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttribute;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexAttributeFormat;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Generates the GLSL that supplies a vertex type's inputs to {@code chunk_vertex.glsl}.
 * <p>
 * With attribute fetch, the inputs are declared as {@code in} variables. When pulled, they are declared as globals of the
 * same names and types, and {@code _vert_fetch()} fills them from the {@code u_VertexData} texture buffer, converting each
 * component the way attribute fetch would for the same {@link GlVertexAttribute}.
 */
public final class VertexFetchGenerator {
    public static final String IMPORT_NAME = "sodium:generated/vertex_fetch.glsl";

    /**
     * The inputs read by {@code chunk_vertex.glsl}, which must change in step with it. Other attributes are left for
     * external shaders to declare themselves.
     */
    public static final Set<String> CHUNK_VERTEX_INPUTS = Set.of("a_PosId", "a_Color", "a_TexCoord", "a_LightCoord", "a_RdhFactor");

    public enum Scope {
        HEADER,
        VERTEX
    }

    public enum Conversion {
        UINT,
        SINT,
        FLOAT_BITS,
        UNORM,
        SNORM,
        UINT_TO_FLOAT,
        SINT_TO_FLOAT
    }

    /**
     * One component of an element, held in bits {@code [shift, shift + bits)} of a 32-bit word. The word index is
     * relative to the start of the header or vertex the component belongs to.
     */
    public record Component(Scope scope, int word, int shift, int bits, Conversion conversion) {}

    public record Element(String name, String glslType, List<Component> components) {}

    private VertexFetchGenerator() {}

    public static Map<String, String> sources(ChunkVertexLayout layout, int verticesPerPrimitive, VertexFetchMode mode, boolean legacyGlsl) {
        return Map.of(IMPORT_NAME, generate(layout, verticesPerPrimitive, mode, legacyGlsl));
    }

    public static List<Element> plan(ChunkVertexLayout layout) {
        var elements = new ArrayList<Element>();

        if (layout.header() != null) {
            addElements(elements, layout.header().format(), Scope.HEADER);
        }

        addElements(elements, layout.vertex(), Scope.VERTEX);

        return elements;
    }

    private static void addElements(List<Element> elements, GlVertexFormat format, Scope scope) {
        for (GlVertexAttribute attribute : format.getAttributes()) {
            if (!CHUNK_VERTEX_INPUTS.contains(attribute.getName())) {
                continue;
            }

            Conversion conversion = conversionOf(attribute);
            int componentSize = attribute.getFormat().size();
            var components = new ArrayList<Component>(attribute.getCount());

            for (int i = 0; i < attribute.getCount(); i++) {
                int offset = attribute.getPointer() + (i * componentSize);
                components.add(new Component(scope, offset / 4, (offset % 4) * 8, componentSize * 8, conversion));
            }

            elements.add(new Element(attribute.getName(), glslType(conversion, attribute.getCount()), components));
        }
    }

    private static Conversion conversionOf(GlVertexAttribute attribute) {
        GlVertexAttributeFormat format = attribute.getFormat();

        if (format.equals(GlVertexAttributeFormat.FLOAT)) {
            if (attribute.isIntType()) {
                throw new IllegalArgumentException("Float attribute " + attribute.getName() + " cannot be an integer type");
            }

            return Conversion.FLOAT_BITS;
        }

        boolean signed = format.equals(GlVertexAttributeFormat.BYTE) || format.equals(GlVertexAttributeFormat.SHORT);

        if (attribute.isIntType()) {
            return signed ? Conversion.SINT : Conversion.UINT;
        } else if (attribute.isNormalized()) {
            return signed ? Conversion.SNORM : Conversion.UNORM;
        } else {
            return signed ? Conversion.SINT_TO_FLOAT : Conversion.UINT_TO_FLOAT;
        }
    }

    private static String glslType(Conversion conversion, int count) {
        String scalar = switch (conversion) {
            case UINT -> "uint";
            case SINT -> "int";
            default -> "float";
        };

        if (count == 1) {
            return scalar;
        }

        String prefix = switch (conversion) {
            case UINT -> "u";
            case SINT -> "i";
            default -> "";
        };

        return prefix + "vec" + count;
    }

    public static String generate(ChunkVertexLayout layout, int verticesPerPrimitive, VertexFetchMode mode, boolean legacyGlsl) {
        if (mode == VertexFetchMode.ATTRIBUTES && !layout.supportsAttributeFetch()) {
            throw new IllegalArgumentException("Layout cannot be fetched through vertex attributes: " + layout);
        }

        int verticesPerRecord = layout.header() != null ? layout.header().verticesPerRecord() : verticesPerPrimitive;
        List<Element> elements = plan(layout);
        var out = new StringBuilder();

        for (Element element : elements) {
            out.append("#define VERT_HAS_").append(element.name()).append('\n');
        }

        out.append('\n');

        String storage = mode == VertexFetchMode.ATTRIBUTES ? "in " : "";

        for (Element element : elements) {
            out.append(storage).append(element.glslType()).append(' ').append(element.name()).append(";\n");
        }

        out.append("\nint _vert_corner;\n\n");

        if (mode == VertexFetchMode.ATTRIBUTES) {
            out.append("void _vert_fetch() {\n");
            out.append("    _vert_corner = gl_VertexID % ").append(verticesPerRecord).append(";\n");
            out.append("}\n");

            return out.toString();
        }

        boolean needsFloatHelper = legacyGlsl && elements.stream()
                .flatMap(e -> e.components().stream())
                .anyMatch(c -> c.conversion() == Conversion.FLOAT_BITS);

        out.append("uniform usamplerBuffer u_VertexData;\n\n");

        if (needsFloatHelper) {
            appendFloatHelper(out);
        }

        int vertexWords = layout.vertex().getStride() / 4;

        out.append("void _vert_fetch() {\n");
        out.append("    _vert_corner = gl_VertexID % ").append(verticesPerRecord).append(";\n");

        if (layout.header() != null) {
            int headerWords = layout.header().format().getStride() / 4;
            int recordWords = headerWords + (verticesPerRecord * vertexWords);

            out.append("    int _vf_record = (gl_VertexID / ").append(verticesPerRecord).append(") * ").append(recordWords).append(";\n");
            out.append("    int _vf_vertex = _vf_record + ").append(headerWords).append(" + (_vert_corner * ").append(vertexWords).append(");\n");
        } else {
            out.append("    int _vf_vertex = gl_VertexID * ").append(vertexWords).append(";\n");
        }

        String fetch = legacyGlsl ? "texelFetchBuffer" : "texelFetch";

        for (Scope scope : Scope.values()) {
            var words = new TreeSet<Integer>();

            for (Element element : elements) {
                for (Component component : element.components()) {
                    if (component.scope() == scope) {
                        words.add(component.word());
                    }
                }
            }

            for (int word : words) {
                out.append("    uint ").append(wordName(scope, word)).append(" = ").append(fetch).append("(u_VertexData, ")
                        .append(scope == Scope.HEADER ? "_vf_record" : "_vf_vertex").append(" + ").append(word).append(").r;\n");
            }
        }

        for (Element element : elements) {
            out.append("    ").append(element.name()).append(" = ");

            if (element.components().size() == 1) {
                out.append(componentExpression(element.components().get(0), legacyGlsl));
            } else {
                out.append(element.glslType()).append('(');

                for (int i = 0; i < element.components().size(); i++) {
                    if (i > 0) {
                        out.append(", ");
                    }

                    out.append(componentExpression(element.components().get(i), legacyGlsl));
                }

                out.append(')');
            }

            out.append(";\n");
        }

        out.append("}\n");

        return out.toString();
    }

    /**
     * Decodes IEEE 754 single-precision bits using only integer and float arithmetic, for GLSL without
     * {@code uintBitsToFloat}. Exact for normal numbers; denormals become zero, and infinities and NaNs are not handled.
     */
    private static void appendFloatHelper(StringBuilder out) {
        out.append("float _vf_bits_to_float(uint b) {\n");
        out.append("    uint e = (b >> 23u) & 0xFFu;\n");
        out.append("    if (e == 0u) return 0.0;\n");
        out.append("    float f = (1.0 + float(b & 0x7FFFFFu) / 8388608.0) * exp2(float(int(e) - 127));\n");
        out.append("    return (b >> 31u) != 0u ? -f : f;\n");
        out.append("}\n\n");
    }

    private static String wordName(Scope scope, int word) {
        return (scope == Scope.HEADER ? "_vf_h" : "_vf_v") + word;
    }

    private static String componentExpression(Component component, boolean legacyGlsl) {
        String word = wordName(component.scope(), component.word());
        int bits = component.bits();

        String unsigned;
        if (bits == 32) {
            unsigned = word;
        } else if (component.shift() == 0) {
            unsigned = "(" + word + " & " + mask(bits) + ")";
        } else {
            unsigned = "((" + word + " >> " + component.shift() + "u) & " + mask(bits) + ")";
        }

        return switch (component.conversion()) {
            case UINT -> unsigned;
            case SINT -> signedExpression(component, word);
            case FLOAT_BITS -> (legacyGlsl ? "_vf_bits_to_float(" : "uintBitsToFloat(") + word + ")";
            case UNORM -> "(float(" + unsigned + ") / " + ((1L << bits) - 1) + ".0)";
            case SNORM -> "max(float(" + signedExpression(component, word) + ") / " + ((1L << (bits - 1)) - 1) + ".0, -1.0)";
            case UINT_TO_FLOAT -> "float(" + unsigned + ")";
            case SINT_TO_FLOAT -> "float(" + signedExpression(component, word) + ")";
        };
    }

    /**
     * Moves the component to the top of the word, then sign-extends it with an arithmetic right shift.
     */
    private static String signedExpression(Component component, String word) {
        int bits = component.bits();

        if (bits == 32) {
            return "int(" + word + ")";
        }

        int leftShift = 32 - component.shift() - bits;
        String raised = leftShift == 0 ? word : "(" + word + " << " + leftShift + "u)";

        return "(int(" + raised + ") >> " + (32 - bits) + ")";
    }

    private static String mask(int bits) {
        return "0x" + Long.toHexString((1L << bits) - 1).toUpperCase() + "u";
    }
}
