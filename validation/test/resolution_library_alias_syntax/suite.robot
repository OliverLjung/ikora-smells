*** Settings ***
Library          r14_lib.py    AS    Gadgets
*** Test Cases ***
I1 Alias Prefix With As
    Gadgets.Lib Only Action    a
I2 Bare Name With As Import
    Lib Only Action    a
I3 Module Name Prefix Hidden By Alias Control
    r14_lib.Lib Only Action    a
