#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:
NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// Nodes where to build
def build_node_map =
[
    'rh850_f1k':   'tvip_build',
    'rh850':       'tvip_build',
    'microsar':    'tvip_microsar_ci_build'
]
String metrics_node = util.metrics_node
def build_node = build_node_map[params.BUILD_CONFIG]


// Git - telematics-cm
def cm_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'


// Git - telematics-testing
def devel_branch_testing = 'refactoring'
def remote_testing = 'buic-scm:p1/project/common/telematics-testing'

// Git - conti-tvip-microsar - conti-tvip-vuc
def tvip_branch = params.GERRIT_REFSPEC ? params.GERRIT_REFSPEC : 'master'
def remote_tvip =  params.BUILD_CONFIG == 'microsar' ? 'microsar' : 'vuc'
remote_tvip = "buic-scm:p1/package/conti/conti-tvip-${remote_tvip}"

// Metrics
def build_status = 'success'
def build_timeout_minutes = 45
def klocwork_timeout_minutes = 120
def kw_build = '0'
def kw_issues = '-1'
def send_to = params.SEND_TO ? params.SEND_TO : '07_WW_MG_TP_VUC, 07_WW_MG_TP_INT'
def stash_name = 'build-properties'
def untracked_files = '0'
def baseline_name
def baseline_name_config = ''
def google_test_build = '0'
def google_test_enabled = 'false'

// Testing - Variables for future testing integration
def test_node_map =
[
    'tvip':             'app && 9x28 && pipeline',
    'Tvip_Vuc':         'app && 9x28 && pipeline',
    'tvip_microsar':    'tvip_microsar'
]
def test_node = test_node_map[params.RELEASE_ID]
def domain = 'TVIP'
def test_stage_result = 'UNKNOWN'
def test_success_rate = 'null'
def test_suite = ''
def test_type = ''
def ci_tags = params.CI_TAGS ?: ''

// Declare variables at global level
def properties_file = "${env.JOB_BASE_NAME}.properties"
def previous_baseline = "${params.PREVIOUS_BASELINE}" ? "${params.PREVIOUS_BASELINE}" : ''
def build_execution = ''

/* Composed */
def checkout_extensions = [[$class: 'CleanBeforeCheckout']]
def is_base = "${params.MERGE_TARGET}" == 'master'
def merge_target = params.MERGE_TARGET ? params.MERGE_TARGET : 'master'
def previous_tools_baseline = "${params.PREVIOUS_TOOLS_BASELINE}" ? "${params.PREVIOUS_TOOLS_BASELINE}" : ''
def is_master = params.CAS_BRANCH == null || "${params.CAS_BRANCH}" == 'master'
if (!is_base && "${params.BUILD_CONFIG}" != 'microsar') {
    /* is_base branches will be merged agains mainline */
    def fast_forward_mode = 'FF' // FF, FF_ONLY, NO_FF
    def merge_remote = 'origin'
    def merge_strategy = 'DEFAULT'  // default, resolve, recursive, octopus, ours, subtree
    pre_build_merge = [$class: 'PreBuildMerge',
        options: [
            fastForwardMode: fast_forward_mode,
            mergeRemote: merge_remote,
            mergeStrategy: merge_strategy,
            mergeTarget: merge_target
        ]
    ]
    checkout_extensions.add(pre_build_merge)
}

/*
*    Now we set the KW projects in case they are needed
*/
String klocwork_project = ''
String klocwork_server = ''
if(klocwork.project_map.containsKey(params.BUILD_CONFIG))
{
    klocwork_project = klocwork.project_map["${params.BUILD_CONFIG}"]['project_vuc']
    klocwork_server = klocwork.project_map["${params.BUILD_CONFIG}"]['server']
}

/*
*   stream_map:
*       Defines what we will need to execute depending on the release_id
*       for example microsar runs as standalone and needs the init stage
*       tvip releases have previously run the init stage in their tvip wrapper
*       due this releases run in paralell scope.
*       Right now Test is not enabled in microsar.
*/
def default_releases = ['tvip_microsar', 'Tvip_Vuc', 'Tvip']
def stream_map = [
    (build_node):
    [
        'Init'       : ['tvip_microsar'],
        'Bootstrap'  : default_releases,
        'Build'      : default_releases,               // Custom Changes
        'Test'       : ['Tvip_Vuc', 'Tvip'],
        'Klocwork'   : ['tvip_microsar'],
        'Review'     : default_releases,
        'Notify'     : default_releases,
        'Metrics'    : default_releases,
    ]
]
def build_stages = stream_map[build_node]

/* Parser */
/* Disable unstable on warning parser,
 * If true, warning messages will avoid jenkins to do the verdict */
def unstableOnWarning = false
def job_results = 'success'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JENKINS_HOME=' + env.JENKINS_HOME,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'BUILD_CONFIG=' + params.BUILD_CONFIG,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'RELEASE_ID=' + params.RELEASE_ID,
/* From gerrit trigger*/
    'GERRIT_BRANCH=' + params.GERRIT_BRANCH,
    'GERRIT_CHANGE_ID=' + params.GERRIT_CHANGE_ID,
    'GERRIT_CHANGE_NUMBER=' + params.GERRIT_CHANGE_NUMBER,
    'GERRIT_CHANGE_OWNER_EMAIL=' + params.GERRIT_CHANGE_OWNER_EMAIL,
    'GERRIT_CHANGE_URL=' + params.GERRIT_CHANGE_URL,
    'GERRIT_PATCHSET_NUMBER=' + params.GERRIT_PATCHSET_NUMBER,
    'GERRIT_PATCHSET_REVISION=' + params.GERRIT_PATCHSET_REVISION,
    'GERRIT_PATCHSET_UPLOADER_EMAIL=' + params.GERRIT_PATCHSET_UPLOADER_EMAIL,
    'GERRIT_PROJECT=' + params.GERRIT_PROJECT,
    'GERRIT_REFSPEC=' + params.GERRIT_REFSPEC,
    'SEND_TO=' + params.GERRIT_CHANGE_OWNER_EMAIL + ',' + params.GERRIT_PATCHSET_UPLOADER_EMAIL + ',' + send_to,
    'SEND_TO_MAINTAINERS=' + send_to,
/* From script */
    'BUILD_STATUS=' + build_status,
    'DOMAIN=' + domain,
    'GOOGLE_TEST_BUILD=' + google_test_build,
    'JOB_RESULTS=' + job_results,
    'KW_BUILD=' + kw_build,
    'KW_ISSUES=' + kw_issues,
    'PREVIOUS_BASELINE=' + previous_baseline,
    'PREVIOUS_TOOLS_BASELINE=' + previous_tools_baseline,
    'TEST_SUCCESS_RATE=' + test_success_rate,
    'TEST_SUITE=' + test_suite,
    'TEST_TYPE=' + test_type,
    'UNTRACKED_FILES=' + untracked_files,
/* From project_map*/
    'KW_PROJECT_VUC=' + klocwork_project,
    'KW_SERVER=' + klocwork_server
]

/***********************************************/
stage_name = 'Init'
/***********************************************/
if(build_stages[stage_name].contains(release_id))
{
  node(metrics_node)
  {
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    timestamps
    {
        deleteDir()
        env_list = update_list("WORKSPACE=${workspace}", env_list)
        checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])
                stage("${stage_name}")
                {
                    withEnv(env_list)
                    {
                        try {
                            sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${GERRIT_CHANGE_ID} init ${GERRIT_PATCHSET_REVISION} ${env.RELEASE_ID}")
                            save_environment(workspace, properties_file, stash_name)
                            currentBuild.description = "${env.GERRIT_PROJECT} ${GERRIT_BRANCH}"
                        } catch(err) {
                            echo err.toString()
                            env_list.add('BUILD_STATUS=failed')
                            currentBuild.result = 'FAILURE'
                        } /* catch */
                    } /* withEnv */
                } /* stage */
      }/* timestamps */
  } /* metrics_node */
} /* Check Stage */

/* Main Execution */
node(build_node)
{
    if (pwd() =~ /@[0-9]+$/) {
      error 'Another build is already running. Only one concurrent build is allowed.'
    }
    /***********************************************/
    stage_name = 'Bootstrap'
    /***********************************************/
    stage("${stage_name}")
    {
    	if(build_stages[stage_name].contains(release_id))
        {
            /* WORKSPACE needs to be calculated for each node execution */
            workspace = util.get_workspace()
            checkout_to = "${workspace}\\telematics-cm"
            env_list = update_list("WORKSPACE=${workspace}", env_list)
            env_list = update_list("BUILD_FILES_URL=${workspace}", env_list)
            git_cleanup_script = "${workspace}\\telematics-cm\\cmlib\\util\\git_cleanup.py"

            bat("IF EXIST ${git_cleanup_script} python3 ${git_cleanup_script} \"${workspace}\"")

            try {
                // Download conti-tvip-microsar conti-tvip-vuc
                git credentialsId: credentials, url: remote_tvip
                checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${tvip_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: checkout_extensions, submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote_tvip}",  name: 'origin', refspec: "${GERRIT_REFSPEC}:${GERRIT_REFSPEC}"]]]

                // Download telematics-cm
                checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${cm_branch}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}"]]]

                if("${params.BUILD_CONFIG}" != 'microsar')
                {
                    bat("${workspace}\\submodules.bat")
                    baseline_name_config = "_${params.BUILD_CONFIG}"
                }

                /* Baseline name is calculated at fetch time */
                baseline_name = get_baseline_name()
    	        baseline_name = "${baseline_name}${baseline_name_config}"

                /*
                    Append the flavor
                    non base flavours called inside a CC job take the baseline from the parameter rather than calculate it
                */
                if(!is_base && "${params.BUILD_CONFIG}" != 'microsar') {
                    print 'INFO: overwriting baseline_name'
                    def baseline_name_old = baseline_name
                    baseline_name = "${baseline_name}_${merge_target}"
                    echo "'${baseline_name_old}' --> '${baseline_name}'"
                } /* is base */
            } catch(err) {
                echo err.toString()
                env_list.add('BUILD_STATUS=failed')
                currentBuild.result = 'FAILURE'
            } /* catch */
            finally {
                env_list = util.updateList("BASELINE_NAME=${baseline_name}", env_list)
                stage_location = "\\\\dpfs01p1\\didt6639\\TELEMATICS_PLATFORM\\Jenkins\\Builds\\ZUD6265G\\${env.JOB_BASE_NAME}\\${params.GERRIT_CHANGE_NUMBER}\\${params.GERRIT_PATCHSET_NUMBER}"
            }
	    }
    }

    /***********************************************/
    stage_name = 'Build'
    /***********************************************/
    if(currentBuild.result != 'FAILURE')
    {
        stage("${stage_name}")
        {
            if(build_stages[stage_name].contains(release_id))
            {
                try
                {
                    withEnv(env_list)
                    {
                        timestamps
                        {
                            bat("IF NOT EXIST ${stage_location} MKDIR ${stage_location}")
                            timeout(build_timeout_minutes) {
                                if ("${env.RELEASE_ID}" == 'tvip_microsar')
                                {
                                    build_execution = "python3 ${checkout_to}\\build_tvip_microsar.py ${env.WORKSPACE} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} \"${stage_location}\""
                                }
                                else
                                {
                                    build_execution = "python3 ${checkout_to}\\git_build_tvip.py ${env.WORKSPACE} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} ${env.BUILD_CONFIG} \"${stage_location}\""
                                }
                                bat(build_execution)
                            } /* timeout */
                        } /* timestamp */
                    } /* withEnv */
                } catch (err) {
                    echo err.toString()
                    bat("ROBOCOPY ${workspace} ${stage_location} *.err /NP /NDL /S /MIN:1 & IF %ERRORLEVEL% LEQ 3 SET ERRORLEVEL=0")
                    env_list.add('BUILD_STATUS=failed')
                    currentBuild.result = 'FAILURE'
                } finally {
                    bat("IF EXIST ${workspace}\\execute.log COPY ${workspace}\\execute.log ${stage_location}\\${env.BASELINE_NAME}_build.log")
                    bat("IF EXIST ${workspace}\\Metrics.log COPY ${workspace}\\Metrics.log ${stage_location}\\Metrics.log")
                    save_environment(workspace, properties_file, stash_name)
                }
            }
	    } /* stage */
    } /* check currentBuild result */

    /***********************************************/
    stage_name = 'Klocwork'
    /***********************************************/
    stage("${stage_name}")
    {
        if(build_stages[stage_name].contains(params.RELEASE_ID))
        {
            env_list = update_environment(stash_name, properties_file, env_list)

            withEnv(env_list)
            {
                timeout(klocwork_timeout_minutes) {
                    try {
                        bat("python3 ${workspace}\\telematics-cm\\windows\\tvip\\run_tvip_klocwork.py ${workspace} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.JOB_BASE_NAME} ${env.KW_SERVER} ${env.KW_PROJECT_VUC} 1 ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} ${env.GERRIT_PROJECT}")

                        if("${params.BUILD_CONFIG}" != 'microsar')
                        {
                            bat("${workspace}\\telematics-cm\\windows\\tvip\\run_tvip_klocworks_bootloader.bat ${workspace} ${env.BASELINE_NAME} ${env.KW_PROJECT_BOOT} ${env.KW_SERVER}")
                        }
                    }
                    catch(Exception e) {
                        echo e.toString()
                        currentBuild.result = 'FAILURE'
                        env_list.add('BUILD_STATUS=failed')
                        env_list.add('KW_BUILD=1')
                    }
                    finally {
                        save_environment(workspace, properties_file, stash_name)
                    }
                } /* timeout */
            } /* withEnv */
        }
    } /* stage */
}  /* build_node */

if(currentBuild.result != 'FAILURE')
{
    /***********************************************/
    stage_name = 'Test'
    /***********************************************/
    stage("${stage_name}")
    {
        if(build_stages[stage_name].contains(release_id))
        {
            node(test_node)
            {
                /* WORKSPACE needs to be calculated for each node execution */
                workspace = util.get_workspace()
                env_list = update_list("WORKSPACE=${workspace}", env_list)
                /* Checkout to telematics-testing and copy ATP_Suites from conti-tvip-vuc */
                checkout changelog: false, poll: false, scm: [$class: 'GitSCM', branches: [[name: "*/${devel_branch_testing}"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}" , url: "${remote_testing}"]]]
                bat returnStdout: true, script: '''IF EXIST atp\\ATP_suites RMDIR /S /Q atp\\ATP_suites'''
                checkout([$class: 'GitSCM', branches: [[name: "*/master"]], doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: 'atp/ATP_suites'], [$class: 'SparseCheckoutPaths', sparseCheckoutPaths: [[path: 'ATP_suites']]]], submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote_tvip}"]]])
                bat returnStatus: true, script: 'xcopy atp\\ATP_suites\\ATP_suites\\*.* atp\\ATP_suites /D/E/R/K/Y && rd /s /q atp\\ATP_suites\\ATP_suites'

                if ("${env.BUILD_CONFIG}" == 'rh850')
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    env_list.add('TEST_RESULT=stable')

                    try {
                        py_tool_check()
                        /* Get test suite from ci tags provided */
                        def test_suites_lst = get_ci_test_suite(ci_tags)
                        /* Future tester-integrator, the following sentence is fixed to the first element of the list since
                         * at the moment this comment is written, TEST stage supports only one test suite execution. It will
                         * be necessary to unpack all the test suites from test_suites_lst and execute all the content.
                         */
                        test_suite = test_suites_lst.getAt(0)
                        test_type = get_test_type(test_suite)
                        env_list = update_list("TEST_SUITE=${test_suite}", env_list)
                        env_list = update_list("TEST_TYPE=${test_type}", env_list)
                        env_list.add("TVIP_CONFIG="+"${env.BUILD_CONFIG}")

                        withEnv(env_list)
                        {
                            bat('py -2 Executor_%DOMAIN%.py %RELEASE_ID% %BASELINE_NAME% %JOB_BASE_NAME% %DOMAIN% %TEST_TYPE% %TEST_SUITE% %GERRIT_CHANGE_NUMBER% %GERRIT_PATCHSET_NUMBER%')
                        } /* withEnv TEST*/
                        junit allowEmptyResults: true, testResults: 'junit\\*.xml'
                        /* Mark the testing as safe */
                        test_stage_result = 'SUCCESS'
                    } /* try */
                    catch(Exception err)
                    {
                        echo err.toString()
                        message = err.getMessage()
                        if(message.endsWith('exit code 143')){
                            /* In case the patchset is aborted by a new execution let it pass */
                            echo "skipping: ${message}"
                            return
                        }
                        currentBuild.result = 'FAILURE'
                        test_stage_result = 'FAILURE'
                        env_list.add('TEST_RESULT=failed')
                        env_list.add('TEST_SUCCESS_RATE=failed')
                    } /* catch */
                }
                else
                {
                    /* By now we only require testing for rh850 due to the lack of dedicated hardware to
                    support rh850_f1k*/
                    echo "Testing is supported for ${env.BUILD_CONFIG} only"
                }
            } /* test_node */
    	}
    } /* stage */
} /* check stage */

node(metrics_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.get_workspace()
    env_list = update_list("WORKSPACE=${workspace}", env_list)

    checkout_to = "${workspace}/.launchers"
    build_status = (currentBuild.result == 'FAILURE') ? 'failed' : 'success'
    checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])
    /***********************************************/
    stage_name = 'Metrics'
    /***********************************************/
    if(currentBuild.result != 'FAILURE')
    {
        stage("${stage_name}")
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            withEnv(env_list)
            {
                if ("${env.BUILD_CONFIG}" == 'rh850')
                {
                    sh("python3 ${checkout_to}/test_metrics_generator.py ${RELEASE_ID} ${BASELINE_NAME} ${BUILD_LOG_URL} ${TEST_RESULT} ${DOMAIN} ${TEST_TYPE}")
                    save_environment(workspace, properties_file, stash_name)
                }
            } /* withEnv */
        } /* stage */
    } /* if */

    /***********************************************/
    stage_name = 'Review'
    /***********************************************/
    stage("${stage_name}")
    {
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
          timestamps
          {
            if(build_status == 'failed') {
                currentBuild.result = 'FAILURE'
                env_list = update_list('BUILD_STATUS=failed', env_list)
            }

            def ret_boot_build = "${env.RELEASE_ID}" == 'tvip_microsar' ? "${env.RET_MICROSAR}" : "${env.RET_BOOTLOADER}"
            def ret_plat_build = "${env.RELEASE_ID}" == 'tvip_microsar' ? '0' : "${env.RET_PLATFORM}"
            sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${env.GERRIT_CHANGE_ID} review ${env.GERRIT_PATCHSET_REVISION} ${env.RELEASE_ID} ${ret_boot_build} ${ret_plat_build} ${env.TEST_SUCCESS_RATE} ${env.UNTRACKED_FILES} ${env.KW_ISSUES} ${env.KW_BUILD} ${env.BASELINE_NAME} ${env.BUILD_STATUS} false ${google_test_enabled} ${env.GOOGLE_TEST_BUILD}")
            save_environment(workspace, properties_file, stash_name)
            env_list = update_environment(stash_name, properties_file, env_list)
            currentBuild.description = "${env.GERRIT_PROJECT} ${env.GERRIT_BRANCH} ${ret_boot_build} ${ret_plat_build} ${env.TEST_SUCCESS_RATE}%"
            if(search_in_list('JOB_RESULTS=failed', env_list))
            {
                currentBuild.result = 'FAILURE'
            }
            archiveArtifacts(artifacts: '*.properties, *.review', onlyIfSuccessful: false)
          }
        } /* withEnv */
    } /* stage */

    /***********************************************/
    stage_name = 'Notify'
    /***********************************************/
    stage("${stage_name}")
    {
        if(currentBuild.result != 'FAILURE')
        {
            env_list = update_environment(stash_name, properties_file, env_list)
            withEnv(env_list)
            {
                if(test_stage_result == 'SUCCESS')
                {
                    sh("python3 ${checkout_to}/test_report_generator.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.TEST_RESULT} ${env.DOMAIN} ${env.TEST_TYPE} ${env.SEND_TO}")
                } else if (test_stage_result == 'FAILURE') {
                    sh("python3 ${checkout_to}/test_error_notification.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.DOMAIN} ${env.TEST_TYPE} ${env.SEND_TO_MAINTAINERS}")
                } else {
                    echo "test_stage_result=${test_stage_result}"
                } /* test_stage_result */
            } /* withEnv */
                save_environment(workspace, properties_file, stash_name)
        }/* check stage */
    }/* stage */

    /* Run parser */
    parsing_rule = "${checkout_to}/config/parsing/bolero"
    step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: unstableOnWarning, useProjectRule: true])
} /* metrics_node */
/* End Main Execution */


/*
 * Method definition
 */
def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    List env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key )
        {
            found = true
            if(element_value != env_value)
            {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ){
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name)
{
    echo "save_environment ${properties_file} ${stash_name}"
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if(isUnix()){
        sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list)
{
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize()

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list)
    {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties)
        {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ? property_value : ' '

            if (environment_key == property_key && environment_value != property_value)
            {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties)
    {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ? property_value : ' '

        for (environment in env_list)
        {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key)
            {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists)
        {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

def get_baseline_name()
{
    baseline_name_file = 'baseline_name'
    baseline_name_command = "git describe --tags > ${baseline_name_file}"

    if(isUnix()){ sh "${baseline_name_command}" } else { bat "${baseline_name_command}" }
    baseline_name = readFile("${baseline_name_file}")
    baseline_name = baseline_name.trim() // Remove endline which causes joins to fail
    return baseline_name
} // get_baseline_name

def get_previous_baseline_name()
{
    previous_baseline_file = 'previous_baseline'
    previous_baseline_command = "git describe --tags --abbrev=0 > ${previous_baseline_file}"

    if(isUnix()){ sh "${previous_baseline_command}" } else { bat "${previous_baseline_command}" }
    previous_baseline_name = readFile("${previous_baseline_file}")
    previous_baseline_name = previous_baseline_name.trim() // Remove endline which causes joins to fail
    return previous_baseline_name
} /* get_previous_baseline_name */

def search_in_list(String element, List env_list)
{
    for (env_elem in env_list)
    {
        if (element == env_elem)
        {
            return true
        }
    } /* for */

    return false
} /* search_in_list */

def py_tool_check()
{
    /* Use only on Windows Environments */
    /* Check if py.exe is available at C:\Windows */
    bat '''
    @ECHO OFF
    if NOT exist "C:\\Windows\\py.exe" (
    echo Copying py.exe
    xcopy .\\resources\\common\\py.exe C:\\Windows\\ /F /C
    )'''
}

def get_ci_test_suite(String ci_tags)
{
    /* Returns test suite(s) name(s) from domain's package using tags as map keys defined on the ATP_Execution_Configs.ini
     * :param String ci_tags: reference tags to use as a map keys i.e rh850,gdcm
     * :return: List test_suites_lst: contains all the elements that matched the tags i.e [rh850=TP_BELL_TVIP_Smoke.xml]
     */

    def workspace_dir = pwd()
	ci_tags = ci_tags.replaceAll(/\s+/,'')
    echo "${workspace_dir}"
	echo "CI_TAGS: ${ci_tags}"
	def ci_suite_stdOut = bat returnStdout: true, script: "python ${workspace_dir}\\resources\\common\\Load_Execution_Options.py ${ci_tags}"
	def pkg_test_suites_stdOut = bat returnStdout: true, script: "for /f %%i in ('FORFILES /p %CD%\\atp\\ATP_suites /S /M *.xml /C \"cmd /c echo @file\"') do @echo %%~i"
	print(ci_suite_stdOut)
	ci_suite_stdOut = ci_suite_stdOut.replaceAll(/\r\n|\r|\n/, ' ')

	if (ci_suite_stdOut.contains('Test suite to execute on CI verification')){
		def suite_pattern = /(?i)verification: (\w+\=tp_(?:bell|watson)_tvip_[\w\-\_\s\.]+(?:.xml)\+)+/
		if (ci_suite_stdOut =~ suite_pattern){
			def test_suites_lst = []
			def matcher = ci_suite_stdOut =~ suite_pattern
			def match_text = matcher[0][0]  //All matching text found
			match_text = match_text.replaceAll(/\s*verification:\s*/, '')
			match_text = match_text.split(/\+/)
			echo "${pkg_test_suites_stdOut}"
			for (String element : match_text){
				def element_key = element.tokenize('=').getAt(0)
				def element_value = element.tokenize('=').getAt(1)
				String display = "Verifying if [${element_value}] is found in package's ATP_suites: "
				if (pkg_test_suites_stdOut.contains(element_value)){
					echo "${display}OK"
					test_suites_lst << element_value}
				else{error "${display}NOK"}}
			print(test_suites_lst)
			return test_suites_lst}
		else{error 'Test suite(s) found did not match the pattern'}}
	else{error 'Test suite or CI TAGS to execute on CI verification were not defined correctly on ATP_Execution_Configs.ini'}
}
def get_test_type(String test_suite)
{
	/* Returns the test type from a test suite
     * :param String test_suite: test suite name i.e TP_BELL_TVIP_Smoke.xml
     * :return: String test_type: test level i.e Smoke
     */
	 def pattern = /(?i)(?:smoke|sanity|integration|regression)/
	 if (test_suite =~ pattern){
		def matcher = test_suite =~ pattern
		def test_type = matcher[0]
		return test_type
	 }
	 else{error 'Test suite's name hasn't defined any test level i.e [Smoke|Sanity|Integration|Regression]'}
}
