*** Settings ***
Resource    ${files}[0]
*** Variables ***
@{files}    ../../../shared assets/res files/keywords.resource
*** Test Cases ***
19_table_list_index
    Shared Action
