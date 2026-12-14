*** Settings ***
Resource          outer.resource
*** Test Cases ***
E1 Inner Keyword Called Directly
    Gizmo Step    a
E2 Outer Keyword Calling Inner Keyword
    Outer Step
