/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.netbeans.modules.nbfx.java.editor.codetemplates;

import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ImportTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Scope;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TypeCastTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Placed;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Request;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateResolver.Resolution;
import org.netbeans.api.nbfx.codetemplates.CodeTemplateText.Parameter;

/**
 * What javac tells of a code template of Java: the kind of tree its abbreviation is typed in,
 * which is what the contexts of the templates name, and what the hints of its parameters mean
 * in the code around - {@code instanceof}, {@code array}, {@code iterable}, {@code newVarName},
 * {@code type}, {@code rightSideType}, {@code iterableElementType} and the names of the class
 * and method it is in. On the trees of javac alone, so that it is the same in a test.
 */
final class JavaTemplateAnalysis {

    /** The context of the header of a class, before its brace, which is no kind of tree. */
    static final String CLASS_HEADER = "CLASS_HEADER";

    private final Trees trees;
    private final CompilationUnitTree unit;
    private final Elements elements;
    private final Types types;
    private final String text;
    private final SourcePositions positions;

    JavaTemplateAnalysis(Trees trees, CompilationUnitTree unit, Elements elements, Types types, String text) {
        this.trees = trees;
        this.unit = unit;
        this.elements = elements;
        this.types = types;
        this.text = text;
        this.positions = trees.getSourcePositions();
    }

    /** The deepest tree that {@code offset} is in: after its start, and not after its end. */
    private TreePath pathAt(int offset) {
        TreePath[] deepest = {new TreePath(unit)};
        new TreePathScanner<Void, Void>() {
            @Override
            public Void scan(Tree tree, Void unused) {
                if (tree != null) {
                    long start = positions.getStartPosition(unit, tree);
                    long end = positions.getEndPosition(unit, tree);
                    if (start >= 0 && start < offset && end >= offset) {
                        super.scan(tree, unused);
                        TreePath here = new TreePath(getCurrentPath(), tree);
                        if (depth(here) > depth(deepest[0])) {
                            deepest[0] = here;
                        }
                    }
                }
                return null;
            }
        }.scan(new TreePath(unit), null);
        return deepest[0];
    }

    private static int depth(TreePath path) {
        int depth = 0;
        for (TreePath up = path; up != null; up = up.getParentPath()) {
            depth++;
        }
        return depth;
    }

    /**
     * The context at {@code offset}, where an abbreviation starts: the kind of the tree it is
     * in, {@link #CLASS_HEADER}, or {@code null} where no template fits - in a comment, in the
     * labels of a case.
     */
    String contextAt(int offset) {
        if (inComment(text, offset)) {
            return null;
        }
        Tree tree = pathAt(offset).getLeaf();
        switch (tree.getKind()) {
            case CASE -> {
                CaseTree aCase = (CaseTree) tree;
                if (aCase.getCaseKind() == CaseTree.CaseKind.RULE) {
                    return null;
                }
                int start = (int) positions.getStartPosition(unit, tree);
                if (start < 0 || text.substring(start, offset).indexOf(':') < 0) {
                    return null;
                }
            }
            case CLASS, INTERFACE, ENUM, RECORD, ANNOTATION_TYPE -> {
                int start = (int) positions.getEndPosition(unit, ((ClassTree) tree).getModifiers());
                if (start <= 0) {
                    start = (int) positions.getStartPosition(unit, tree);
                }
                if (start < 0 || start > offset || text.substring(start, offset).indexOf('{') < 0) {
                    return CLASS_HEADER;
                }
                // The templates say CLASS for the members of any type.
                return Tree.Kind.CLASS.name();
            }
            default -> {
            }
        }
        return tree.getKind().name();
    }

    /** Whether {@code offset} is in a comment of {@code text}, as its characters tell it. */
    static boolean inComment(String text, int offset) {
        int index = 0;
        int end = Math.min(offset, text.length());
        while (index < end) {
            char c = text.charAt(index);
            if (c == '/' && index + 1 < text.length() && text.charAt(index + 1) == '/') {
                int line = text.indexOf('\n', index);
                if (line < 0 || line >= end) {
                    return true;
                }
                index = line + 1;
            } else if (c == '/' && index + 1 < text.length() && text.charAt(index + 1) == '*') {
                int close = text.indexOf("*/", index + 2);
                if (close < 0 || close + 2 > end) {
                    return true;
                }
                index = close + 2;
            } else if (text.startsWith("\"\"\"", index)) {
                int close = text.indexOf("\"\"\"", index + 3);
                index = close < 0 ? end : close + 3;
            } else if (c == '"' || c == '\'') {
                index++;
                while (index < end && text.charAt(index) != c && text.charAt(index) != '\n') {
                    index += text.charAt(index) == '\\' ? 2 : 1;
                }
                index++;
            } else {
                index++;
            }
        }
        return false;
    }

    /** What the parameters of the template of {@code request} are in the code around it. */
    Resolution resolve(Request request) {
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> imports = new LinkedHashSet<>();
        TreePath path = pathAt(Math.min(request.start() + 1, text.length()));
        List<VariableElement> variables = variablesAt(path, request.start());
        Set<String> used = new HashSet<>();
        for (Placed placed : request.parameters()) {
            Parameter parameter = placed.parameter();
            for (Map.Entry<String, String> hint : parameter.hints().entrySet()) {
                String value = valueOf(hint.getKey(), hint.getValue(), placed, path, variables, used, imports);
                if (value != null) {
                    values.put(parameter.name(), value);
                    break;
                }
            }
        }
        return new Resolution(values, List.copyOf(imports));
    }

    private String valueOf(String hint, String said, Placed placed, TreePath path, List<VariableElement> variables,
            Set<String> used, Set<String> imports) {
        return switch (hint) {
            case "instanceof" -> nameOf(variableOf(said, variables, used), used);
            case "array" -> nameOf(first(variables, used, type -> type.getKind() == TypeKind.ARRAY), used);
            case "iterable" -> nameOf(first(variables, used, this::isIterable), used);
            case "newVarName" -> newName(placed.parameter().defaultValue(), variables);
            case "type" -> typeNamed(said, imports);
            case "rightSideType" -> rightSideType(placed.offset(), imports);
            case "iterableElementType" -> iterableElementType(placed.offset(), imports);
            case "currClassName" -> enclosingClass(path, false);
            case "currClassFQName" -> enclosingClass(path, true);
            case "currMethodName" -> enclosingMethod(path);
            case "currPackageName" -> unit.getPackageName() == null ? "" : unit.getPackageName().toString();
            default -> null;
        };
    }

    private interface TypeTest {
        boolean fits(TypeMirror type);
    }

    private static String nameOf(VariableElement variable, Set<String> used) {
        if (variable == null) {
            return null;
        }
        // Two parameters of a template are not the same variable where there is another.
        used.add(variable.getSimpleName().toString());
        return variable.getSimpleName().toString();
    }

    private static VariableElement first(List<VariableElement> variables, Set<String> used, TypeTest test) {
        VariableElement fallback = null;
        for (VariableElement variable : variables) {
            TypeMirror type = variable.asType();
            if (type == null || type.getKind() == TypeKind.ERROR || !test.fits(type)) {
                continue;
            }
            if (!used.contains(variable.getSimpleName().toString())) {
                return variable;
            }
            if (fallback == null) {
                fallback = variable;
            }
        }
        return fallback;
    }

    /** The nearest variable that is a {@code typeName}: a primitive, a qualified name, or {@code <any>}. */
    private VariableElement variableOf(String typeName, List<VariableElement> variables, Set<String> used) {
        if ("<any>".equals(typeName)) {
            return first(variables, used, type -> true);
        }
        TypeMirror wanted = typeOf(typeName);
        if (wanted == null) {
            return null;
        }
        return first(variables, used, type -> types.isAssignable(types.erasure(type), wanted));
    }

    private TypeMirror typeOf(String typeName) {
        for (TypeKind kind : TypeKind.values()) {
            if (kind.isPrimitive() && kind.name().toLowerCase(java.util.Locale.ROOT).equals(typeName)) {
                return types.getPrimitiveType(kind);
            }
        }
        TypeElement element = elements.getTypeElement(typeName);
        return element == null ? null : types.erasure(element.asType());
    }

    private boolean isIterable(TypeMirror type) {
        TypeMirror iterable = typeOf("java.lang.Iterable");
        return iterable != null && type.getKind() == TypeKind.DECLARED && types.isAssignable(types.erasure(type), iterable);
    }

    /**
     * The variables there are at {@code path} that were declared before {@code before}: the
     * nearest first - the locals of the innermost block from the last, as javac lists them, then those around, then
     * the fields of the class, which a static method has only if they are static.
     */
    private List<VariableElement> variablesAt(TreePath path, int before) {
        List<VariableElement> variables = new ArrayList<>();
        Scope scope;
        try {
            scope = trees.getScope(path);
        } catch (RuntimeException ex) {
            return variables;
        }
        ExecutableElement method = scope == null ? null : scope.getEnclosingMethod();
        boolean inStatic = method != null && method.getModifiers().contains(Modifier.STATIC);
        TypeElement type = scope == null ? null : scope.getEnclosingClass();
        for (Scope around = scope; around != null; around = around.getEnclosingScope()) {
            List<VariableElement> here = new ArrayList<>();
            for (Element local : around.getLocalElements()) {
                switch (local.getKind()) {
                    case LOCAL_VARIABLE, PARAMETER, EXCEPTION_PARAMETER, RESOURCE_VARIABLE, BINDING_VARIABLE -> {
                        Tree declared = trees.getTree(local);
                        long start = declared == null ? -1 : positions.getStartPosition(unit, declared);
                        String name = local.getSimpleName().toString();
                        if (start < before && !name.isEmpty() && !name.equals("this") && !name.equals("super")) {
                            here.add((VariableElement) local);
                        }
                    }
                    default -> {
                    }
                }
            }
            variables.addAll(here);
            if (around.getEnclosingClass() != type) {
                break;
            }
        }
        if (type != null) {
            for (Element member : elements.getAllMembers(type)) {
                if (member.getKind() == ElementKind.FIELD
                        && (!inStatic || member.getModifiers().contains(Modifier.STATIC))) {
                    variables.add((VariableElement) member);
                }
            }
        }
        return variables;
    }

    /** {@code wanted}, or with a number after it where a local variable has that name. */
    private static String newName(String wanted, List<VariableElement> variables) {
        Set<String> taken = new HashSet<>();
        for (VariableElement variable : variables) {
            if (variable.getKind() != ElementKind.FIELD) {
                taken.add(variable.getSimpleName().toString());
            }
        }
        String name = wanted;
        for (int count = 1; taken.contains(name); count++) {
            name = wanted + count;
        }
        return name;
    }

    /** The name to write {@code qualified} with: its simple name, with the import it needs. */
    private String typeNamed(String qualified, Set<String> imports) {
        TypeElement element = elements.getTypeElement(qualified);
        if (element == null) {
            return null;
        }
        return name(element.asType().getKind() == TypeKind.DECLARED ? types.erasure(element.asType()) : element.asType(),
                imports);
    }

    /** The type of what the variable declared at {@code offset}, where its type is written, is given. */
    private String rightSideType(int offset, Set<String> imports) {
        for (TreePath path = pathAt(Math.min(offset + 1, text.length())); path != null; path = path.getParentPath()) {
            if (path.getLeaf() instanceof VariableTree variable) {
                ExpressionTree given = variable.getInitializer();
                while (given instanceof TypeCastTree cast) {
                    // What it is cast to is what this very parameter says: the type of what is cast is asked.
                    given = cast.getExpression();
                }
                if (given == null) {
                    return null;
                }
                return name(trees.getTypeMirror(new TreePath(path, given)), imports);
            }
        }
        return null;
    }

    /** The type of the elements of what the for loop at {@code offset} goes over. */
    private String iterableElementType(int offset, Set<String> imports) {
        for (TreePath path = pathAt(Math.min(offset + 1, text.length())); path != null; path = path.getParentPath()) {
            if (path.getLeaf() instanceof EnhancedForLoopTree loop) {
                TypeMirror over = trees.getTypeMirror(new TreePath(path, loop.getExpression()));
                if (over == null) {
                    return null;
                }
                if (over.getKind() == TypeKind.ARRAY) {
                    return name(((ArrayType) over).getComponentType(), imports);
                }
                TypeMirror element = elementOf(over);
                return element == null ? null : name(element, imports);
            }
        }
        return null;
    }

    /** The argument of the {@code Iterable} that {@code type} is; {@code Object} when it says none. */
    private TypeMirror elementOf(TypeMirror type) {
        if (type.getKind() != TypeKind.DECLARED) {
            return null;
        }
        TypeElement iterable = elements.getTypeElement("java.lang.Iterable");
        if (iterable == null) {
            return null;
        }
        List<TypeMirror> pending = new ArrayList<>(List.of(type));
        for (int i = 0; i < pending.size() && i < 64; i++) {
            TypeMirror candidate = pending.get(i);
            if (candidate.getKind() == TypeKind.DECLARED && types.asElement(candidate) == iterable) {
                List<? extends TypeMirror> arguments = ((DeclaredType) candidate).getTypeArguments();
                TypeElement object = elements.getTypeElement("java.lang.Object");
                return arguments.isEmpty() ? (object == null ? null : object.asType()) : arguments.get(0);
            }
            pending.addAll(types.directSupertypes(candidate));
        }
        return null;
    }

    /** How {@code type} is written: with simple names, and the imports they need; {@code null} for none. */
    private String name(TypeMirror type, Set<String> imports) {
        if (type == null) {
            return null;
        }
        switch (type.getKind()) {
            case DECLARED -> {
                DeclaredType declared = (DeclaredType) type;
                TypeElement element = (TypeElement) declared.asElement();
                String simple = element.getSimpleName().toString();
                if (simple.isEmpty()) {
                    return null;
                }
                String written = written(element, imports);
                if (declared.getTypeArguments().isEmpty()) {
                    return written;
                }
                List<String> arguments = new ArrayList<>();
                for (TypeMirror argument : declared.getTypeArguments()) {
                    String name = name(argument, imports);
                    arguments.add(name == null ? "?" : name);
                }
                return written + '<' + String.join(", ", arguments) + '>';
            }
            case ARRAY -> {
                String component = name(((ArrayType) type).getComponentType(), imports);
                return component == null ? null : component + "[]";
            }
            case TYPEVAR -> {
                TypeVariable variable = (TypeVariable) type;
                String name = variable.asElement().getSimpleName().toString();
                // A captured one has no name to write: what it is at most.
                return name.startsWith("<") || name.startsWith("capture") || name.contains("#") ? name(variable.getUpperBound(), imports) : name;
            }
            case WILDCARD -> {
                WildcardType wildcard = (WildcardType) type;
                if (wildcard.getExtendsBound() != null) {
                    return name(wildcard.getExtendsBound(), imports);
                }
                return "Object";
            }
            case BOOLEAN, BYTE, SHORT, INT, LONG, CHAR, FLOAT, DOUBLE -> {
                return type.getKind().name().toLowerCase(java.util.Locale.ROOT);
            }
            default -> {
                return null;
            }
        }
    }

    /** The name {@code element} is written with here, noting the import it needs. */
    private String written(TypeElement element, Set<String> imports) {
        String qualified = element.getQualifiedName().toString();
        String simple = element.getSimpleName().toString();
        if (element.getNestingKind().isNested()) {
            Element outer = element.getEnclosingElement();
            return outer instanceof TypeElement type ? written(type, imports) + '.' + simple : simple;
        }
        String itsPackage = elements.getPackageOf(element).getQualifiedName().toString();
        String ours = unit.getPackageName() == null ? "" : unit.getPackageName().toString();
        if (itsPackage.equals("java.lang") || itsPackage.equals(ours)) {
            return simple;
        }
        for (ImportTree imported : unit.getImports()) {
            if (imported.isStatic()) {
                continue;
            }
            String name = imported.getQualifiedIdentifier().toString();
            if (name.equals(qualified) || name.equals(itsPackage + ".*")) {
                return simple;
            }
            if (name.endsWith('.' + simple)) {
                // Another type has that name here.
                return qualified;
            }
        }
        imports.add(qualified);
        return simple;
    }

    private static String enclosingClass(TreePath path, boolean qualified) {
        for (TreePath up = path; up != null; up = up.getParentPath()) {
            if (up.getLeaf() instanceof ClassTree type && !type.getSimpleName().isEmpty()) {
                if (!qualified) {
                    return type.getSimpleName().toString();
                }
                StringBuilder name = new StringBuilder(type.getSimpleName());
                for (TreePath outer = up.getParentPath(); outer != null; outer = outer.getParentPath()) {
                    if (outer.getLeaf() instanceof ClassTree enclosing && !enclosing.getSimpleName().isEmpty()) {
                        name.insert(0, enclosing.getSimpleName() + ".");
                    } else if (outer.getLeaf() instanceof CompilationUnitTree unit && unit.getPackageName() != null) {
                        name.insert(0, unit.getPackageName() + ".");
                    }
                }
                return name.toString();
            }
        }
        return null;
    }

    private static String enclosingMethod(TreePath path) {
        for (TreePath up = path; up != null; up = up.getParentPath()) {
            if (up.getLeaf() instanceof MethodTree method) {
                return method.getName().toString();
            }
        }
        return null;
    }
}
