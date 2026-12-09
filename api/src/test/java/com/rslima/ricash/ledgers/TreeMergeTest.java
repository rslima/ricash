package com.rslima.ricash.ledgers;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TreeMergeTest {

    private record Node(String id, String parentId, String name) {
    }

    private final TreeMerge treeMerge = new TreeMerge();

    @Test
    void topDown_putsParentsBeforeChildren_breadthFirst() {
        var nodes = List.of(
                new Node("food", "exp", "Food"),
                new Node("exp", null, "Expenses"),
                new Node("bank", null, "Bank"),
                new Node("lunch", "food", "Lunch"));

        var ordered = treeMerge.topDown(nodes, Node::id, Node::parentId);

        assertThat(ordered).extracting(Node::id).containsExactly("exp", "bank", "food", "lunch");
    }

    @Test
    void topDown_treatsAForeignParentAsRoot_andSkipsCycles() {
        var nodes = List.of(
                new Node("stray", "elsewhere", "Stray"),
                new Node("a", "b", "A"),
                new Node("b", "a", "B"));

        var ordered = treeMerge.topDown(nodes, Node::id, Node::parentId);

        assertThat(ordered).extracting(Node::id).containsExactly("stray");
    }

    @Test
    void paths_useNameKeysFromTheRoot() {
        var nodes = List.of(
                new Node("exp", null, " Expenses "),
                new Node("food", "exp", "FOOD"));

        var paths = treeMerge.paths(nodes, Node::id, Node::parentId, Node::name);

        assertThat(paths).containsEntry("exp", List.of("expenses"))
                .containsEntry("food", List.of("expenses", "food"));
    }

    @Test
    void siblingKey_matchesNamesIgnoringCaseAndSurroundingSpace() {
        assertThat(treeMerge.siblingKey("p", " Food ")).isEqualTo(treeMerge.siblingKey("p", "food"));
        assertThat(treeMerge.siblingKey("p", "Food")).isNotEqualTo(treeMerge.siblingKey("q", "Food"));
    }
}
