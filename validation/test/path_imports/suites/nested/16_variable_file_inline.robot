*** Settings ***
Variables    ${{'../../variables/' + 'paths.py'}}
Resource    ${RESOURCE_PATH}
*** Test Cases ***
16_variable_file_inline
    Path Target
