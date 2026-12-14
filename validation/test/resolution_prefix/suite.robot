*** Settings ***
Library          Collections
Resource          helper.resource
*** Test Cases ***
J1 Standard Library Prefix
    BuiltIn.Log    x
J2 Resource Name Prefix
    helper.Gizmo Step    a
J3 Prefix With Missing Keyword Control
    helper.Missing Step    a
