*** Settings ***

*** Variables ***
${DIR}       /work
${SCRIPT}    run.sh

*** Test Cases ***
Path Defined
    Run Keyword And Return Status    ${DIR}/${SCRIPT}    arg

Path Undefined
    Run Keyword And Return Status    ${NOPE_DIR}/${NOPE_SCRIPT}    arg

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation
