*** Settings ***
*** Variables ***
${DIR}    work/x
${SCRIPT}    run_it.sh
*** Test Cases ***
Q1 Name Present In Run Keyword And Return Status
    ${s}    Run Keyword And Return Status    Copy Thing To Box    ${DIR}/${SCRIPT}    ns
Q2 Name Present In Two Line Form
    ${s}    Run Keyword And Return Status
    ...    Copy Thing To Box    ${DIR}/${SCRIPT}    ns
Q3 Name Dropped Path In Name Slot Control
    ${s}    Run Keyword And Return Status    ${DIR}/${SCRIPT}    ns
*** Keywords ***
Copy Thing To Box
    [Arguments]    @{args}
    No Operation
