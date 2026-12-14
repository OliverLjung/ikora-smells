*** Settings ***
Library          Collections
Variables        data_table.yaml
Variables        data_scalars.yaml

*** Test Cases ***
Y01 Name From A Table In A Variable File With Multi Line Lists
    ${parts}    Get From Dictionary    ${TABLE}    key one
    Run Keyword    ${parts}[0]

Y01a Name From A Variable File With Comments And Placeholder Text
    Run Keyword    ${NAME_A}

Y01b Path Shaped Target From Two Values Of A Variable File With Comments And Placeholder Text
    Run Keyword    ${DIR}/${SCRIPT}

*** Keywords ***
Probe Red
    No Operation

Probe Blue
    No Operation
