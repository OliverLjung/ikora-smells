*** Settings ***
Library          r14_lib.py    WITH NAME    Gadgets
*** Test Cases ***
H1 Alias Prefix
    Gadgets.Lib Only Action    a
H2 Bare Name With Alias Import
    Lib Only Action    a
H3 Undefined Alias Control
    Wrong.Lib Only Action    a
