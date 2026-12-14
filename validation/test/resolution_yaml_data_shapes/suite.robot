*** Settings ***
Library          Collections
Variables        table.yaml
Resource         helper.resource

*** Test Cases ***
Y1 Key With Spaces
    ${parts}    Get From Dictionary    ${CMDS_A}    alpha list --all
    Run Keyword    ${parts}[0]

Y2 Multi Line Flow Sequence
    ${parts}    Get From Dictionary    ${CMDS_A}    beta show
    Run Keyword    ${parts}[0]

Y3 Plain Key Block Sequence Control
    ${parts}    Get From Dictionary    ${CMDS_A}    gamma
    Run Keyword    ${parts}[0]
