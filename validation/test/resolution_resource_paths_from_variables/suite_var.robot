*** Settings ***
Resource          ${HELPER}
*** Variables ***
${HELPER}    ${CURDIR}/helper.resource
*** Test Cases ***
D1 Resource Path From A Suite Variable
    Gizmo Step    a
