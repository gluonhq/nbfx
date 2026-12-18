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
package org.netbeans.modules.nbfx.java.editor.processor.semantics;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LiteralTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.Tree.Kind;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import org.netbeans.api.java.source.CompilationInfo;
import org.netbeans.api.java.source.support.ErrorAwareTreePathScanner;
import org.netbeans.api.nbfx.editor.TextPosResult;
import org.netbeans.api.nbfx.editor.TokenCategory;
import org.openide.util.NbBundle;

/**
 * Finds what a file declares and never uses - a local variable never read, a private field never
 * read, a private method, constructor or type never used - and returns a warning over the name of
 * each, worded as NetBeans words them.
 * <p>
 * The detection is that of NetBeans' {@code UnusedDetector} ({@code java.editor.base}, which this
 * editor replaces), for what can be decided within the file: local variables, parameters of
 * private methods, and private members. What is not private can be used from another file, which
 * is for the index to say, and is not looked at here. It works on what javac gives of a source -
 * its tree, its elements and its types - and on its text, in which the names are found.
 * Apart from NetBeans, nothing is said of:
 * <ul>
 * <li>what is under a {@code @SuppressWarnings("unused")}, its own or of what it is declared in;</li>
 * <li>a member that has an annotation: an annotation is how a member is given to what uses it
 * from outside the code - {@code @FXML} for the FXML file of a controller, {@code @Inject},
 * {@code @Autowired} or {@code @Resource} for what injects it, {@code @PostConstruct} for what
 * calls it, those of an entity for what stores it - and which ones do is not for this to list;
 * nor of the parameters of a method or constructor that has one. Listed instead are the few that
 * are known to say nothing of who uses a member, and so do not keep it from being told of:
 * {@code @SuppressWarnings}, {@code @Deprecated}, {@code @SafeVarargs}, and those that say
 * whether it can be {@code null} - {@code @Nullable}, {@code @NonNull} and their like, of the
 * {@linkplain #NULLNESS_PACKAGES packages} that are known to have them;</li>
 * <li>a member looked up by its name with {@code Class.getDeclaredField},
 * {@code getDeclaredMethod} or {@code getDeclaredConstructor}, as one looked up with
 * {@code MethodHandles.Lookup} is in NetBeans: in the class named, or in any when it is not
 * named as {@code X.class};</li>
 * <li>the fields, the methods or the constructors of a class that is asked for all of them, with
 * {@code Class.getDeclaredFields}, {@code getDeclaredMethods} or
 * {@code getDeclaredConstructors}: each is looked up, as if by its name, in the class named or
 * in any. Neither by its name nor with the others is one looked up by {@code getField},
 * {@code getFields} and their like, which give the public ones alone;</li>
 * <li>the parameters of a private method or constructor that is referred to
 * ({@code this::onClick}, {@code Item::new}): it is given where a function is asked for, and has
 * the parameters of that function whether it uses them or not - they cannot be taken out of it.
 * NetBeans tells of them, rightly and often against what was meant;</li>
 * <li>a variable without a name ({@code _}).</li>
 * </ul>
 * As in NetBeans, a member that only a Javadoc names, with a {@code {@link}}, is not used by
 * it; {@code x++} reads {@code x}, and {@code x += 1} by itself does not.
 */
final class JavaUnusedAnalyzer {

    /** Why an element is told of. */
    enum Reason {
        NOT_WRITTEN_READ, NOT_WRITTEN, NOT_READ, NOT_USED
    }

    /**
     * Something declared and never used.
     *
     * @param element what is declared
     * @param declaration where it is declared
     * @param reason what it lacks
     */
    record Unused(Element element, TreePath declaration, Reason reason) {
    }

    private enum Use {
        READ, WRITTEN, USED
    }

    private static final Set<ElementKind> LOCAL_VARIABLES = EnumSet.of(
            ElementKind.LOCAL_VARIABLE, ElementKind.RESOURCE_VARIABLE,
            ElementKind.EXCEPTION_PARAMETER, ElementKind.BINDING_VARIABLE, ElementKind.PARAMETER);

    /** The methods the serialization of an object looks for by name, private as they are, and how many parameters each has. */
    private static final Map<String, Integer> SERIALIZATION_METHODS = Map.of(
            "writeObject", 1, "readObject", 1, "readResolve", 0, "writeReplace", 0, "readObjectNoData", 0);

    /** The annotations that say nothing of who uses what they are on. */
    private static final Set<String> SILENT_ANNOTATIONS = Set.of(
            SuppressWarnings.class.getName(), Deprecated.class.getName(), SafeVarargs.class.getName());

    /**
     * The names of the annotations that say whether what they are on can be {@code null}, which
     * says nothing of who uses it: in one of the {@link #NULLNESS_PACKAGES}.
     */
    private static final Set<String> NULLNESS_ANNOTATIONS = Set.of(
            "Nullable", "NonNull", "Nonnull", "NotNull", "CheckForNull", "NullAllowed", "NullUnknown");

    /**
     * The packages whose {@link #NULLNESS_ANNOTATIONS} are those of the nullness of a value. By
     * name alone they are not known: {@code @NotNull} of {@code jakarta.validation.constraints}
     * is a rule that a validator reads off the field, and does give it to something.
     */
    private static final Set<String> NULLNESS_PACKAGES = Set.of(
            "javax.annotation", "jakarta.annotation", "org.jetbrains.annotations", "org.jspecify.annotations",
            "org.checkerframework.checker.nullness.qual", "edu.umd.cs.findbugs.annotations",
            "org.eclipse.jdt.annotation", "org.springframework.lang", "androidx.annotation",
            "org.netbeans.api.annotations.common");

    private static final Set<ElementKind> MEMBERS = EnumSet.of(
            ElementKind.FIELD, ElementKind.ENUM_CONSTANT, ElementKind.METHOD, ElementKind.CONSTRUCTOR,
            ElementKind.CLASS, ElementKind.INTERFACE, ElementKind.ENUM, ElementKind.RECORD,
            ElementKind.ANNOTATION_TYPE);

    private JavaUnusedAnalyzer() {
    }

    /**
     * The warnings of what a source declares and never uses.
     *
     * @param info the compilation of the source, resolved
     * @param source the text of the source, which the offsets of the tree are in
     * @param lineStarts the offset each line of the source starts at
     * @param editLine the 0-based line being typed in, whose declarations are left alone until
     *                 it is done with; {@code -1} for none
     * @return a warning over the name of each unused element, with its message
     */
    static List<TextPosResult> analyze(CompilationInfo info, String source, int[] lineStarts, int editLine) {
        return analyze(info.getCompilationUnit(), info.getTrees(), info.getElements(), info.getTypes(),
                source, lineStarts, editLine);
    }

    /** As {@link #analyze(CompilationInfo, String, int[], int)}, of what javac gives of the source. */
    static List<TextPosResult> analyze(CompilationUnitTree unit, Trees trees, Elements elements, Types types,
            String source, int[] lineStarts, int editLine) {
        List<TextPosResult> results = new ArrayList<>();
        SourcePositions positions = trees.getSourcePositions();
        for (Unused unused : find(unit, trees, elements, types)) {
            int[] span = nameSpan(unused, unit, positions, source);
            if (span == null) {
                continue;
            }
            TextPosResult result = TextPosResult.from(span[0], span[1], lineStarts,
                    TokenCategory.WARNING.style(), message(unused));
            if (editLine >= 0 && result.start().index() == editLine) {
                continue;
            }
            results.add(result);
        }
        return results;
    }

    /**
     * Where the name of an unused element is in the source: its start and its end, or
     * {@code null} when it is not found. The tree of a declaration starts at its modifiers, so
     * the name is looked for after them and, where there is one, after the type.
     */
    private static int[] nameSpan(Unused unused, CompilationUnitTree unit, SourcePositions positions, String source) {
        Tree leaf = unused.declaration().getLeaf();
        String name = unused.element().getSimpleName().toString();
        long from = positions.getStartPosition(unit, leaf);
        long to = positions.getEndPosition(unit, leaf);
        Tree before = null;
        Tree modifiers = null;
        if (leaf instanceof VariableTree variable) {
            before = variable.getType();
            modifiers = variable.getModifiers();
            if (variable.getInitializer() != null) {
                to = positions.getStartPosition(unit, variable.getInitializer());
            }
        } else if (leaf instanceof MethodTree method) {
            before = method.getReturnType();
            modifiers = method.getModifiers();
            if (unused.element().getKind() == ElementKind.CONSTRUCTOR) {
                // The name of a constructor in the source is that of its class.
                name = unused.element().getEnclosingElement().getSimpleName().toString();
            }
        } else if (leaf instanceof ClassTree type) {
            modifiers = type.getModifiers();
        } else {
            return null;
        }
        for (Tree skipped : new Tree[] {modifiers, before}) {
            long end = skipped == null ? -1 : positions.getEndPosition(unit, skipped);
            if (end > from) {
                from = end;
            }
        }
        if (from < 0 || name.isEmpty()) {
            return null;
        }
        int limit = (int) Math.min(to < 0 ? source.length() : to, source.length());
        int at = findWord(source, name, (int) from, limit);
        return at < 0 ? null : new int[] {at, at + name.length()};
    }

    /** Where {@code word} is in {@code text} as a whole identifier, from {@code from} and before {@code to}, comments apart; or -1. */
    static int findWord(String text, String word, int from, int to) {
        int i = from;
        while (i < to) {
            char c = text.charAt(i);
            if (c == '/' && i + 1 < to && text.charAt(i + 1) == '/') {
                int end = text.indexOf('\n', i);
                i = end < 0 ? to : end + 1;
            } else if (c == '/' && i + 1 < to && text.charAt(i + 1) == '*') {
                int end = text.indexOf("*/", i + 2);
                i = end < 0 ? to : end + 2;
            } else if (Character.isJavaIdentifierStart(c)) {
                int end = i + 1;
                while (end < text.length() && Character.isJavaIdentifierPart(text.charAt(end))) {
                    end++;
                }
                if (end <= to && end - i == word.length() && text.startsWith(word, i)) {
                    return i;
                }
                i = end;
            } else {
                i++;
            }
        }
        return -1;
    }

    /** What is said of an unused element, as NetBeans' hint says it. */
    static String message(Unused unused) {
        String name = unused.element().getSimpleName().toString();
        return switch (unused.reason()) {
            case NOT_WRITTEN_READ -> message("Unused.neitherReadOrWritten", name);
            case NOT_WRITTEN -> message("Unused.notWritten", name);
            case NOT_READ -> message("Unused.notRead", name);
            case NOT_USED -> unused.element().getKind() == ElementKind.CONSTRUCTOR
                    ? message("Unused.notUsedConstructor")
                    : message("Unused.notUsed", name);
        };
    }

    private static String message(String key, Object... arguments) {
        return NbBundle.getMessage(JavaUnusedAnalyzer.class, key, arguments);
    }

    /**
     * What a source declares and never uses, in the order it is declared.
     *
     * @param unit the tree of the source, resolved
     * @param trees the trees of its compilation
     * @param elements the elements of its compilation
     * @param types the types of its compilation
     * @return the unused elements, each with where it is declared and what it lacks
     */
    static List<Unused> find(CompilationUnitTree unit, Trees trees, Elements elements, Types types) {
        UnusedVisitor visitor = new UnusedVisitor(trees, elements, types);
        visitor.scan(unit, null);
        List<Unused> result = new ArrayList<>();
        for (Map.Entry<Element, TreePath> entry : visitor.declarations.entrySet()) {
            Element element = entry.getKey();
            Reason reason = reason(elements, types, element, visitor);
            if (reason != null && !isLeftAlone(element) && !isGiven(elements, types, element)
                    && !visitor.isOfAFunction(element)) {
                result.add(new Unused(element, entry.getValue(), reason));
            }
        }
        return result;
    }

    /** What {@code element} lacks to be used, or {@code null} when it is used, or not for this to say. */
    private static Reason reason(Elements elements, Types types, Element element, UnusedVisitor visitor) {
        Set<Use> uses = visitor.uses.getOrDefault(element, Set.of());
        boolean isPrivate = element.getModifiers().contains(Modifier.PRIVATE);
        if (LOCAL_VARIABLES.contains(element.getKind())) {
            boolean written = uses.contains(Use.WRITTEN);
            boolean read = uses.contains(Use.READ);
            if (!written && !read) {
                return Reason.NOT_WRITTEN_READ;
            }
            return !written ? Reason.NOT_WRITTEN : !read ? Reason.NOT_READ : null;
        }
        if (!isPrivate) {
            return null;
        }
        if (element.getKind().isField()) {
            if (isSerializationField(elements, types, element)
                    || visitor.isLookedUp(element, visitor.lookedUpFields)) {
                return null;
            }
            boolean written = uses.contains(Use.WRITTEN);
            boolean read = uses.contains(Use.READ);
            if (!written && !read) {
                return Reason.NOT_WRITTEN_READ;
            }
            return !written ? Reason.NOT_WRITTEN : !read ? Reason.NOT_READ : null;
        }
        if (element.getKind() == ElementKind.CONSTRUCTOR || element.getKind() == ElementKind.METHOD) {
            ExecutableElement method = (ExecutableElement) element;
            // Private, it overrides nothing and is the main method of nothing: used here or not at all.
            if (uses.contains(Use.USED)
                    || isSerializationMethod(elements, types, method)
                    || visitor.isLookedUp(element, visitor.lookedUpMethods)) {
                return null;
            }
            return Reason.NOT_USED;
        }
        if (element.getKind().isClass() || element.getKind().isInterface()) {
            return uses.contains(Use.USED) ? null : Reason.NOT_USED;
        }
        return null;
    }

    /**
     * Whether {@code element} is not of the hand of who wrote the source: what javac declares by
     * itself, as the constructor of a record, or a parameter that the method has because of what
     * calls it - the constructor of a record, a method of the serialization.
     */
    private static boolean isGiven(Elements elements, Types types, Element element) {
        if (elements.getOrigin(element) != Elements.Origin.EXPLICIT) {
            return true;
        }
        if (element.getKind() == ElementKind.PARAMETER
                && element.getEnclosingElement() instanceof ExecutableElement method) {
            return elements.getOrigin(method) != Elements.Origin.EXPLICIT
                    || (method.getKind() == ElementKind.CONSTRUCTOR
                    && method.getEnclosingElement().getKind() == ElementKind.RECORD)
                    || isSerializationMethod(elements, types, method);
        }
        return false;
    }

    /** Whether nothing is to be said of {@code element}, used or not. */
    private static boolean isLeftAlone(Element element) {
        String name = element.getSimpleName().toString();
        if (element.getKind() != ElementKind.CONSTRUCTOR && (name.isEmpty() || name.equals("_"))) {
            return true;
        }
        // An annotation of its own gives a member to something outside the code that uses it; and
        // the parameters of a method so given are what that something calls it with.
        Element member = element.getKind() == ElementKind.PARAMETER ? element.getEnclosingElement() : element;
        if (member != null && MEMBERS.contains(member.getKind())) {
            for (AnnotationMirror annotation : member.getAnnotationMirrors()) {
                if (!isSilent(annotation)) {
                    return true;
                }
            }
        }
        for (Element at = element; at != null; at = at.getEnclosingElement()) {
            for (AnnotationMirror annotation : at.getAnnotationMirrors()) {
                if (isAnnotation(annotation, SuppressWarnings.class.getName()) && suppresses(annotation, "unused")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether {@code annotation} is one that says nothing of who uses what it is on. */
    private static boolean isSilent(AnnotationMirror annotation) {
        if (!(annotation.getAnnotationType().asElement() instanceof TypeElement type)) {
            return false;
        }
        String name = type.getQualifiedName().toString();
        if (SILENT_ANNOTATIONS.contains(name)) {
            return true;
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 && NULLNESS_ANNOTATIONS.contains(name.substring(dot + 1))
                && NULLNESS_PACKAGES.contains(name.substring(0, dot));
    }

    private static boolean isAnnotation(AnnotationMirror annotation, String type) {
        Element declared = annotation.getAnnotationType().asElement();
        return declared instanceof TypeElement typeElement && typeElement.getQualifiedName().contentEquals(type);
    }

    private static boolean suppresses(AnnotationMirror annotation, String warning) {
        for (AnnotationValue value : annotation.getElementValues().values()) {
            Object held = value.getValue();
            if (warning.equals(held)) {
                return true;
            }
            if (held instanceof List<?> values) {
                for (Object one : values) {
                    if (one instanceof AnnotationValue each && warning.equals(each.getValue())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether {@code field} is one the serialization of its class reads by name: never used in the code, and not unused. */
    private static boolean isSerializationField(Elements elements, Types types, Element field) {
        if (!field.getModifiers().contains(Modifier.FINAL) || !field.getModifiers().contains(Modifier.STATIC)
                || !isInSerializable(elements, types, field)) {
            return false;
        }
        return field.getSimpleName().contentEquals("serialPersistentFields")
                || (field.getSimpleName().contentEquals("serialVersionUID") && field.asType().getKind() == TypeKind.LONG);
    }

    /** Whether {@code method} is one the serialization of its class calls by name. */
    private static boolean isSerializationMethod(Elements elements, Types types, ExecutableElement method) {
        Integer parameters = SERIALIZATION_METHODS.get(method.getSimpleName().toString());
        return parameters != null && parameters == method.getParameters().size() && isInSerializable(elements, types, method);
    }

    /** Whether the class of {@code member} is serializable; and so when it cannot be told, not to warn in doubt. */
    private static boolean isInSerializable(Elements elements, Types types, Element member) {
        Element enclosing = member.getEnclosingElement();
        if (enclosing == null || !enclosing.getKind().isClass()) {
            return true;
        }
        TypeMirror type = enclosing.asType();
        Element serializable = elements.getTypeElement("java.io.Serializable");
        if (type == null || type.getKind() != TypeKind.DECLARED || serializable == null) {
            return true;
        }
        return types.isSubtype(type, serializable.asType());
    }

    /** Whether {@code field} is the field of a component of a record: read by its accessor and written by its constructor. */
    private static boolean isRecordComponentField(Element field) {
        if (field.getKind() != ElementKind.FIELD || field.getEnclosingElement().getKind() != ElementKind.RECORD) {
            return false;
        }
        for (Element sibling : field.getEnclosingElement().getEnclosedElements()) {
            if (sibling.getKind() == ElementKind.RECORD_COMPONENT && sibling.getSimpleName().equals(field.getSimpleName())) {
                return true;
            }
        }
        return false;
    }

    /** Collects what is declared, and how each element is used. */
    private static final class UnusedVisitor extends ErrorAwareTreePathScanner<Void, Void> {

        private final Map<Element, Set<Use>> uses = new HashMap<>();
        /** In the order of the text, so that the warnings are. */
        private final Map<Element, TreePath> declarations = new LinkedHashMap<>();
        /** The names looked up reflectively with {@link MethodHandles.Lookup}, by the type they are looked up in. */
        private final Map<Element, Set<String>> lookedUpMethods = new HashMap<>();
        private final Map<Element, Set<String>> lookedUpFields = new HashMap<>();
        /** The types asked for all their methods, and for all their fields; {@code null} among them for a type not named. */
        private final Set<Element> allMethodsOf = new HashSet<>();
        private final Set<Element> allFieldsOf = new HashSet<>();
        private final Set<String> stringLiterals = new HashSet<>();
        /** The methods and constructors referred to, as {@code this::run} and {@code A::new}. */
        private final Set<Element> references = new HashSet<>();
        private final TypeElement methodHandlesLookup;
        private final TypeElement javaLangClass;
        private final Trees trees;
        private final Elements elements;
        private final Types types;
        /** The method being scanned: a call to itself does not make it used. */
        private ExecutableElement scanned;

        UnusedVisitor(Trees trees, Elements elements, Types types) {
            this.trees = trees;
            this.elements = elements;
            this.types = types;
            this.methodHandlesLookup = elements.getTypeElement(MethodHandles.Lookup.class.getCanonicalName());
            this.javaLangClass = elements.getTypeElement(Class.class.getCanonicalName());
        }

        boolean isLookedUp(Element element, Map<Element, Set<String>> lookedUp) {
            String name = element.getKind() == ElementKind.CONSTRUCTOR ? "<init>" : element.getSimpleName().toString();
            if (isLookedUp(element.getEnclosingElement(), name, lookedUp) || isLookedUp(null, name, lookedUp)) {
                return true;
            }
            // Its class asked for all there is of its kind: the constructors are asked for by themselves.
            Set<Element> all = element.getKind().isField() ? allFieldsOf
                    : element.getKind() == ElementKind.METHOD ? allMethodsOf : null;
            return all != null && (all.contains(element.getEnclosingElement()) || all.contains(null));
        }

        private boolean isLookedUp(Element owner, String name, Map<Element, Set<String>> lookedUp) {
            Set<String> names = lookedUp.get(owner);
            // A null name is a lookup by a name that is not a literal: any literal of the source may be it.
            return names != null && (names.contains(name) || (stringLiterals.contains(name) && names.contains(null)));
        }

        @Override
        public Void visitIdentifier(IdentifierTree node, Void p) {
            handleUse();
            return super.visitIdentifier(node, p);
        }

        @Override
        public Void visitMemberSelect(MemberSelectTree node, Void p) {
            handleUse();
            return super.visitMemberSelect(node, p);
        }

        @Override
        public Void visitMemberReference(MemberReferenceTree node, Void p) {
            handleUse();
            Element referred = trees.getElement(getCurrentPath());
            if (referred instanceof ExecutableElement) {
                references.add(referred);
            }
            return super.visitMemberReference(node, p);
        }

        /**
         * Whether {@code element} is a parameter of a method or constructor that is referred
         * to: one of the function it is given as, which the method does not choose.
         */
        private boolean isOfAFunction(Element element) {
            return element.getKind() == ElementKind.PARAMETER && references.contains(element.getEnclosingElement());
        }

        @Override
        public Void visitNewClass(NewClassTree node, Void p) {
            handleUse();
            return super.visitNewClass(node, p);
        }

        private void handleUse() {
            Element element = trees.getElement(getCurrentPath());
            if (element == null) {
                return;
            }
            boolean isPrivate = element.getModifiers().contains(Modifier.PRIVATE);
            if (LOCAL_VARIABLES.contains(element.getKind()) || (element.getKind().isField() && isPrivate)) {
                TreePath use = getCurrentPath();
                boolean written = false;
                boolean read = false;
                // Up from the use to what is done with it: assigned to, read, or only stated.
                while (true) {
                    TreePath parent = use.getParentPath();
                    Tree leaf = parent.getLeaf();
                    if (leaf instanceof AssignmentTree assignment) {
                        if (assignment.getVariable() == use.getLeaf()) {
                            written = true;
                        } else if (assignment.getExpression() == use.getLeaf()) {
                            read = true;
                        }
                        break;
                    }
                    if (leaf instanceof CompoundAssignmentTree compound) {
                        if (compound.getVariable() == use.getLeaf()) {
                            // x += 1 reads x only if what it gives is used in turn.
                            use = parent;
                            continue;
                        }
                        read = true;
                        break;
                    }
                    if (leaf.getKind() != Kind.EXPRESSION_STATEMENT) {
                        read = true;
                    }
                    break;
                }
                if (written) {
                    addUse(element, Use.WRITTEN);
                }
                if (read) {
                    addUse(element, Use.READ);
                }
            } else if (isPrivate && (element.getKind() != ElementKind.METHOD || scanned != element)) {
                addUse(element, Use.USED);
            }
        }

        private void addUse(Element element, Use use) {
            uses.computeIfAbsent(element, _ -> EnumSet.noneOf(Use.class)).add(use);
        }

        @Override
        public Void visitClass(ClassTree node, Void p) {
            ExecutableElement outer = scanned;
            try {
                scanned = null;
                handleDeclaration(getCurrentPath());
                return super.visitClass(node, p);
            } finally {
                scanned = outer;
            }
        }

        @Override
        public Void visitVariable(VariableTree node, Void p) {
            handleDeclaration(getCurrentPath());
            return super.visitVariable(node, p);
        }

        @Override
        public Void visitMethod(MethodTree node, Void p) {
            ExecutableElement outer = scanned;
            try {
                Element element = trees.getElement(getCurrentPath());
                scanned = element != null && element.getKind() == ElementKind.METHOD ? (ExecutableElement) element : null;
                handleDeclaration(getCurrentPath());
                return super.visitMethod(node, p);
            } finally {
                scanned = outer;
            }
        }

        private void handleDeclaration(TreePath path) {
            Element element = trees.getElement(path);
            if (element == null) {
                return;
            }
            declarations.put(element, path);

            if (element.getKind() == ElementKind.PARAMETER) {
                addUse(element, Use.WRITTEN);
                // Only the parameters of a private method that has a body are for it to use: those
                // of any other are part of what it is to whoever calls or overrides it.
                boolean read = true;
                if (path.getParentPath().getLeaf() instanceof MethodTree method) {
                    Set<Modifier> modifiers = method.getModifiers().getFlags();
                    if (method.getParameters().contains(path.getLeaf()) && modifiers.contains(Modifier.PRIVATE)
                            && !modifiers.contains(Modifier.ABSTRACT) && !modifiers.contains(Modifier.NATIVE)) {
                        read = false;
                    }
                }
                if (read) {
                    addUse(element, Use.READ);
                }
            } else if (element.getKind() == ElementKind.EXCEPTION_PARAMETER) {
                // There are good reasons to catch an exception and not look at it.
                addUse(element, Use.READ);
                addUse(element, Use.WRITTEN);
            } else if (element.getKind() == ElementKind.BINDING_VARIABLE) {
                addUse(element, Use.WRITTEN);
            } else if (element.getKind() == ElementKind.LOCAL_VARIABLE) {
                if (path.getParentPath().getLeaf() instanceof EnhancedForLoopTree loop && loop.getVariable() == path.getLeaf()) {
                    addUse(element, Use.WRITTEN);
                }
            } else if (isRecordComponentField(element)) {
                addUse(element, Use.READ);
                addUse(element, Use.WRITTEN);
            } else if (element.getKind().isField()) {
                addUse(element, Use.WRITTEN);
            } else if (element.getKind() == ElementKind.CONSTRUCTOR && element.getModifiers().contains(Modifier.PRIVATE)
                    && ((ExecutableElement) element).getParameters().isEmpty() && isOfUtilityClass(element)) {
                // The private constructor that keeps a class of static members from being made.
                addUse(element, Use.USED);
            }

            if (path.getLeaf() instanceof VariableTree variable && variable.getInitializer() != null) {
                addUse(element, Use.WRITTEN);
            }
        }

        private boolean isOfUtilityClass(Element constructor) {
            TypeElement type = (TypeElement) constructor.getEnclosingElement();
            TypeElement object = elements.getTypeElement("java.lang.Object");
            if (type.getModifiers().contains(Modifier.ABSTRACT) || !type.getInterfaces().isEmpty()
                    || (object != null && !types.isSameType(type.getSuperclass(), object.asType()))) {
                return false;
            }
            for (Element sibling : type.getEnclosedElements()) {
                if (sibling.getKind() == ElementKind.CONSTRUCTOR && !sibling.equals(constructor)) {
                    return false;
                }
                if ((sibling.getKind().isField() || sibling.getKind() == ElementKind.METHOD)
                        && !sibling.getModifiers().contains(Modifier.STATIC)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public Void visitLiteral(LiteralTree node, Void p) {
            if (node.getKind() == Kind.STRING_LITERAL) {
                stringLiterals.add((String) node.getValue());
            }
            return super.visitLiteral(node, p);
        }

        /**
         * A member asked of a {@code Class} by its name: looked up in the class that is named as
         * {@code X.class}, and in any class when it is another expression - {@code getClass()},
         * a variable - that this cannot tell the class of. A class asked for all its fields,
         * methods or constructors has each of them looked up.
         */
        private void handleReflection(MethodInvocationTree node, String method) {
            Map<Element, Set<String>> lookedUp = null;
            Set<Element> all = null;
            boolean named = false;
            switch (method) {
                // Those without "Declared" give the public ones, and none that is told of here.
                case "getDeclaredFields" -> all = allFieldsOf;
                case "getDeclaredMethods" -> all = allMethodsOf;
                case "getDeclaredConstructors" -> lookedUp = lookedUpMethods;
                case "getDeclaredField" -> {
                    lookedUp = lookedUpFields;
                    named = true;
                }
                case "getDeclaredMethod" -> {
                    lookedUp = lookedUpMethods;
                    named = true;
                }
                case "getDeclaredConstructor" -> lookedUp = lookedUpMethods;
                default -> {
                    return;
                }
            }
            Element lookedUpIn = null;
            if (node.getMethodSelect() instanceof MemberSelectTree select
                    && select.getExpression() instanceof MemberSelectTree type
                    && type.getIdentifier().contentEquals("class")) {
                TreePath selectPath = new TreePath(getCurrentPath(), select);
                lookedUpIn = trees.getElement(new TreePath(new TreePath(selectPath, type), type.getExpression()));
            }
            if (all != null) {
                all.add(lookedUpIn);
                return;
            }
            String name = "<init>";
            if (named) {
                if (node.getArguments().isEmpty()) {
                    return;
                }
                name = node.getArguments().get(0) instanceof LiteralTree literal && literal.getKind() == Kind.STRING_LITERAL
                        ? (String) literal.getValue() : null;
            }
            lookedUp.computeIfAbsent(lookedUpIn, _ -> new HashSet<>()).add(name);
        }

        @Override
        public Void visitMethodInvocation(MethodInvocationTree node, Void p) {
            Element invoked = trees.getElement(new TreePath(getCurrentPath(), node.getMethodSelect()));
            if (invoked != null && methodHandlesLookup != null && invoked.getEnclosingElement() == methodHandlesLookup
                    && !node.getArguments().isEmpty()) {
                ExpressionTree type = node.getArguments().get(0);
                Element lookedUpIn = null;
                if (type instanceof MemberSelectTree select && select.getIdentifier().contentEquals("class")) {
                    lookedUpIn = trees.getElement(
                            new TreePath(new TreePath(getCurrentPath(), type), select.getExpression()));
                }
                String name = null;
                if (node.getArguments().size() > 1 && node.getArguments().get(1) instanceof LiteralTree literal
                        && literal.getKind() == Kind.STRING_LITERAL) {
                    name = (String) literal.getValue();
                }
                switch (invoked.getSimpleName().toString()) {
                    case "findStatic", "findVirtual", "findSpecial" ->
                        lookedUpMethods.computeIfAbsent(lookedUpIn, _ -> new HashSet<>()).add(name);
                    case "findConstructor" ->
                        lookedUpMethods.computeIfAbsent(lookedUpIn, _ -> new HashSet<>()).add("<init>");
                    case "findGetter", "findSetter", "findStaticGetter", "findStaticSetter", "findStaticVarHandle",
                            "findVarHandle" ->
                        lookedUpFields.computeIfAbsent(lookedUpIn, _ -> new HashSet<>()).add(name);
                    default -> { }
                }
            } else if (invoked != null && javaLangClass != null && invoked.getEnclosingElement() == javaLangClass) {
                handleReflection(node, invoked.getSimpleName().toString());
            }
            return super.visitMethodInvocation(node, p);
        }
    }
}
