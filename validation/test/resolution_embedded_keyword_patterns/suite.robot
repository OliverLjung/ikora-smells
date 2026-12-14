*** Settings ***
*** Test Cases ***
K1 Embedded Plain
    Open Main Panel
K2 Embedded With Regular Expression
    Add 3 Items
K3 Embedded Regular Expression Mismatch Control
    Add three Items
*** Keywords ***
Open ${name} Panel
    No Operation
Add ${n:\d+} Items
    No Operation
